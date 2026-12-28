package com.gregperlinli.certvault.oauth;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gregperlinli.certvault.config.properties.OAuthServerProperties;
import com.gregperlinli.certvault.domain.entities.OAuthAuthorization;
import com.gregperlinli.certvault.domain.entities.OAuthClient;
import com.gregperlinli.certvault.mapper.OAuthAuthorizationMapper;
import com.gregperlinli.certvault.mapper.OAuthClientMapper;
import com.gregperlinli.certvault.utils.AuthUtils;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.settings.ClientSettings;
import org.springframework.security.oauth2.server.authorization.settings.OAuth2TokenFormat;
import org.springframework.security.oauth2.server.authorization.settings.TokenSettings;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * OAuth clients: the CertVault CLI, dynamically registered clients, and clients identified by a metadata document.
 * All are public clients (no secret), so PKCE is always required.
 *
 * @author gregPerlinLi
 * @since 2026-12-23
 */
@Component
@Slf4j
public class OAuthClients implements RegisteredClientRepository {

    static final String DCR = "DCR";
    static final String CIMD = "CIMD";

    private static final int FETCHES_PER_MINUTE = 20;

    /** How long an expired document is still used while its server cannot be reached */
    private static final Duration STALE = Duration.ofDays(7);

    @Resource
    OAuthClientMapper clientMapper;

    @Resource
    OAuthAuthorizationMapper authorizationMapper;

    @Resource
    ClientMetadataFetcher fetcher;

    @Resource
    OAuthServerProperties properties;

    private final WindowLimiter fetches = new WindowLimiter(Duration.ofMinutes(1));

    @Override
    public void save(RegisteredClient registeredClient) {
        throw new UnsupportedOperationException("Clients are registered through register()");
    }

    @Override
    public RegisteredClient findById(String id) {
        if ( OAuthResources.official(id) ) {
            return cli();
        }
        OAuthClient c = clientMapper.selectById(id);
        return c == null ? null : registered(c);
    }

    @Override
    public RegisteredClient findByClientId(String clientId) {
        if ( OAuthResources.official(clientId) ) {
            return cli();
        }
        if ( clientId == null || clientId.length() > 500 ) {
            return null;
        }
        if ( clientId.contains("://") ) {
            return fetcher.accepts(clientId) ? document(clientId) : null;
        }
        OAuthClient c = clientMapper.selectOne(new QueryWrapper<OAuthClient>().eq("client_id", clientId), false);
        return c == null ? null : registered(c);
    }

    private RegisteredClient document(String clientId) {
        OAuthClient known = clientMapper.selectOne(new QueryWrapper<OAuthClient>().eq("client_id", clientId), false);
        LocalDateTime now = LocalDateTime.now();
        if ( known != null && known.getExpiresAt().isAfter(now) ) {
            return registered(known);
        }
        boolean usable = known != null && known.getExpiresAt().plus(STALE).isAfter(now);
        if ( !fetches.allow(remoteAddress(), FETCHES_PER_MINUTE) ) {
            return usable ? registered(known) : null;
        }
        ClientMetadataFetcher.Document doc;
        try {
            doc = fetcher.fetch(clientId);
        } catch ( Exception e ) {
            log.warn("OAuth client metadata {} not usable: {}", clientId, e.getMessage());
            return usable ? registered(known) : null;
        }
        OAuthClient c = known == null ? new OAuthClient() : known;
        c.setClientId(clientId);
        c.setKind(CIMD);
        c.setClientName(displayName(doc.clientName()));
        c.setClientUri(cut(doc.clientUri(), 500));
        c.setRedirectUris(join(doc.redirectUris()));
        c.setExpiresAt(now.plus(doc.maxAge()));
        if ( known != null ) {
            clientMapper.updateById(c);
            return registered(c);
        }
        c.setId(UUID.randomUUID().toString());
        c.setCreatedAt(now);
        try {
            clientMapper.insert(c);
        } catch ( DuplicateKeyException e ) {
            // Fetched by another request at the same time
            c = clientMapper.selectOne(new QueryWrapper<OAuthClient>().eq("client_id", clientId), false);
        }
        return registered(c);
    }

    /**
     * Dynamic client registration; the caller has checked the redirect URIs
     */
    public OAuthClient register(String name, String uri, List<String> redirectUris) {
        OAuthClient c = new OAuthClient();
        c.setId(UUID.randomUUID().toString());
        c.setClientId("dcr_" + AuthUtils.randomToken(18));
        c.setKind(DCR);
        c.setClientName(displayName(name));
        c.setClientUri(cut(uri, 500));
        c.setRedirectUris(join(redirectUris));
        c.setCreatedAt(LocalDateTime.now());
        clientMapper.insert(c);
        return c;
    }

    /** Delete clients nobody has authorized (any more) */
    int cleanup() {
        LocalDateTime before = LocalDateTime.now().minus(properties.getDcr().getUnusedTtl());
        int n = 0;
        for ( OAuthClient c : clientMapper.selectList(new QueryWrapper<OAuthClient>().select("id")
                .lt("created_at", before).orderByAsc("created_at").last("LIMIT 1000")) ) {
            if ( !authorizationMapper.exists(new QueryWrapper<OAuthAuthorization>().eq("client_ref", c.getId())) ) {
                n += clientMapper.deleteById(c.getId());
            }
        }
        return n;
    }

    private RegisteredClient cli() {
        return base(OAuthResources.CLI_CLIENT_ID, OAuthResources.CLI_CLIENT_ID, "CertVault CLI", true)
                .redirectUri("http://127.0.0.1/callback").redirectUri("http://[::1]/callback")
                .redirectUri("http://localhost/callback")
                .authorizationGrantType(AuthorizationGrantType.DEVICE_CODE)
                .build();
    }

    private RegisteredClient registered(OAuthClient c) {
        return base(c.getId(), c.getClientId(), c.getClientName(), false)
                .redirectUris(u -> u.addAll(List.of(c.getRedirectUris().split("\n"))))
                .build();
    }

    private RegisteredClient.Builder base(String id, String clientId, String name, boolean official) {
        return RegisteredClient.withId(id).clientId(clientId).clientName(name)
                .clientAuthenticationMethod(ClientAuthenticationMethod.NONE)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN)
                .scopes(s -> s.addAll(OAuthResources.scopes(official)))
                .clientSettings(ClientSettings.builder().requireProofKey(true).requireAuthorizationConsent(true).build())
                .tokenSettings(TokenSettings.builder().accessTokenFormat(OAuth2TokenFormat.REFERENCE)
                        .accessTokenTimeToLive(properties.getAccessTokenTtl())
                        .refreshTokenTimeToLive(properties.getRefreshTokenTtl())
                        .deviceCodeTimeToLive(properties.getRequestTtl())
                        .reuseRefreshTokens(false).build());
    }

    /** Names are chosen by the client and shown to users: no control or text direction characters */
    static String displayName(String name) {
        String clean = name == null ? "" : name.replaceAll("[\\p{C}\\p{Zl}\\p{Zp}]", "").strip();
        return clean.isEmpty() ? "Unnamed application" : cut(clean, 100);
    }

    private static String join(List<String> uris) {
        StringBuilder sb = new StringBuilder();
        for ( String u : uris.stream().distinct().toList() ) {
            if ( sb.length() + u.length() + 1 > 4000 ) {
                break;
            }
            sb.append(sb.isEmpty() ? "" : "\n").append(u);
        }
        return sb.toString();
    }

    private static String cut(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }

    private static String remoteAddress() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes a
                ? a.getRequest().getRemoteAddr() : "";
    }
}
