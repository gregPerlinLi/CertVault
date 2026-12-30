package com.gregperlinli.certvault.oauth;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.gregperlinli.certvault.config.properties.OAuthServerProperties;
import com.gregperlinli.certvault.domain.entities.OAuthAuthorization;
import com.gregperlinli.certvault.domain.entities.OAuthRefreshHistory;
import com.gregperlinli.certvault.mapper.OAuthAuthorizationMapper;
import com.gregperlinli.certvault.mapper.OAuthRefreshHistoryMapper;
import com.gregperlinli.certvault.utils.AuthUtils;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationCode;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;

/**
 * Storage of the authorization server's codes and tokens. Only hashes are stored, so a loaded authorization
 * contains just the token that was presented. The version column makes sure that a code or refresh token is
 * exchanged once, even by concurrent requests on several replicas.
 *
 * @author gregPerlinLi
 * @since 2026-12-23
 */
@Component
public class OAuthGrantStore implements OAuth2AuthorizationService {

    /** Waiting for the user */
    static final String PENDING = "PENDING";
    /** The user agreed, no tokens yet */
    static final String APPROVED = "APPROVED";
    static final String ACTIVE = "ACTIVE";
    static final String DENIED = "DENIED";
    static final String REVOKED = "REVOKED";

    /** Attribute of loaded authorizations: the resource their tokens are bound to */
    static final String RESOURCE = "certvault.resource";
    private static final String VERSION = "certvault.version";
    /** Loaded by the revocation endpoint: the next save ends the authorization */
    private static final String REVOKING = "certvault.revoking";

    /**
     * A replaced refresh token presented again this soon is a concurrent request or a retry: it is refused, but the
     * authorization is not revoked
     */
    private static final Duration REUSE_GRACE = Duration.ofSeconds(30);

    /** Shortest time between two polls of a device code (clients wait 5 seconds) */
    private static final Duration POLL_INTERVAL = Duration.ofSeconds(4);

    /** New authorization requests per address and minute on each replica */
    private static final int REQUESTS_PER_MINUTE = 60;

    @Resource
    OAuthAuthorizationMapper mapper;

    @Resource
    OAuthRefreshHistoryMapper historyMapper;

    @Resource
    OAuthServerProperties properties;

    @Resource
    OAuthResources resources;

    @Resource
    OAuthClients clients;

    @Resource
    OAuthRevoker revoker;

    private final WindowLimiter requests = new WindowLimiter(Duration.ofMinutes(1));

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void save(OAuth2Authorization a) {
        Integer version = a.getAttribute(VERSION);
        if ( version == null ) {
            insertDevice(a);
            return;
        }
        if ( Boolean.TRUE.equals(a.getAttribute(REVOKING)) ) {
            revoker.revoke(mapper.selectById(a.getId()), "client");
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        UpdateWrapper<OAuthAuthorization> u = new UpdateWrapper<OAuthAuthorization>().eq("id", a.getId())
                .eq("version", version).set("version", version + 1).set("code_used", true);
        var access = a.getAccessToken();
        var refresh = a.getRefreshToken();
        if ( access == null || refresh == null ) {
            // A code that was invalidated without being exchanged
            u.set("status", DENIED).set("expires_at", now);
        } else {
            LocalDateTime expires = local(refresh.getToken().getExpiresAt());
            u.in("status", APPROVED, ACTIVE).set("status", ACTIVE).set("expires_at", expires)
                    .set("access_hash", AuthUtils.sha256(access.getToken().getTokenValue()))
                    .set("access_scopes", String.join(" ", access.getToken().getScopes()))
                    .set("access_issued_at", local(access.getToken().getIssuedAt()))
                    .set("access_expires_at", local(access.getToken().getExpiresAt()))
                    .set("refresh_hash", AuthUtils.sha256(refresh.getToken().getTokenValue()))
                    .set("refresh_issued_at", local(refresh.getToken().getIssuedAt()))
                    .set("refresh_expires_at", expires)
                    .set("last_used_at", now);
            OAuthAuthorization old = mapper.selectById(a.getId());
            if ( old != null && old.getRefreshHash() != null && old.getVersion().equals(version) ) {
                OAuthRefreshHistory h = new OAuthRefreshHistory();
                h.setTokenHash(old.getRefreshHash());
                h.setAuthorizationId(old.getId());
                h.setUsedAt(now);
                h.setExpiresAt(old.getRefreshExpiresAt());
                try {
                    historyMapper.insert(h);
                } catch ( org.springframework.dao.DuplicateKeyException e ) {
                    throw new OAuth2AuthenticationException(OAuth2ErrorCodes.INVALID_GRANT);
                }
            }
        }
        if ( mapper.update(null, u) != 1 ) {
            // Exchanged or revoked by another request in the meantime
            throw new OAuth2AuthenticationException(OAuth2ErrorCodes.INVALID_GRANT);
        }
    }

    private void insertDevice(OAuth2Authorization a) {
        var device = a.getToken(OAuth2DeviceCode.class);
        var user = a.getToken(OAuth2UserCode.class);
        RegisteredClient client = clients.findById(a.getRegisteredClientId());
        if ( device == null || user == null || client == null ) {
            throw new IllegalStateException("Only device authorizations are created by the framework");
        }
        HttpServletRequest request = RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes r
                ? r.getRequest() : null;
        String[] asked = request == null ? null : request.getParameterValues("resource");
        String resource = resources.resolve(client.getClientId(), asked == null ? null : asked.length == 1 ? asked[0] : asked);
        if ( resource == null ) {
            throw invalidTarget();
        }
        Set<String> scopes = a.getAttribute(OAuth2ParameterNames.SCOPE);
        OAuthAuthorization row = pending(client, AuthorizationGrantType.DEVICE_CODE, resource,
                scopes == null || scopes.isEmpty() ? client.getScopes() : scopes, request);
        row.setId(a.getId());
        row.setDeviceCodeHash(AuthUtils.sha256(device.getToken().getTokenValue()));
        row.setUserCodeHash(AuthUtils.sha256(user.getToken().getTokenValue()));
        mapper.insert(row);
    }

    /** A request waiting for the user, not stored yet */
    OAuthAuthorization pending(RegisteredClient client, AuthorizationGrantType grant, String resource,
                               Collection<String> scopes, HttpServletRequest request) {
        if ( request != null && !requests.allow(request.getRemoteAddr(), REQUESTS_PER_MINUTE) ) {
            throw new OAuth2AuthenticationException(new OAuth2Error("temporarily_unavailable", "Too many requests.", null));
        }
        LocalDateTime now = LocalDateTime.now();
        OAuthAuthorization row = new OAuthAuthorization();
        row.setId(UUID.randomUUID().toString());
        row.setVersion(0);
        row.setClientRef(client.getId());
        row.setClientId(client.getClientId());
        row.setClientName(client.getClientName());
        row.setGrantType(grant.getValue());
        row.setStatus(PENDING);
        row.setResourceUri(resource);
        row.setRequestedScopes(String.join(" ", scopes));
        row.setCodeUsed(false);
        row.setCreatedAt(now);
        row.setExpiresAt(now.plus(properties.getRequestTtl()));
        if ( request != null ) {
            row.setRequestIp(request.getRemoteAddr());
            String agent = request.getHeader("User-Agent");
            row.setRequestAgent(agent == null || agent.length() <= 500 ? agent : agent.substring(0, 500));
        }
        return row;
    }

    @Override
    public void remove(OAuth2Authorization authorization) {
        mapper.deleteById(authorization.getId());
    }

    @Override
    public OAuth2Authorization findById(String id) {
        // Not needed by the endpoints in use, and tokens could not be restored from their hashes
        return null;
    }

    @Override
    public OAuth2Authorization findByToken(String token, OAuth2TokenType type) {
        String hash = AuthUtils.sha256(token);
        if ( type == null ) {
            OAuthAuthorization row = one("access_hash", hash);
            boolean access = row != null;
            row = access ? row : one("refresh_hash", hash);
            if ( row == null || !ACTIVE.equals(row.getStatus()) ) {
                return null;
            }
            OAuth2Authorization.Builder b = builder(row).attribute(REVOKING, true);
            return (access ? b.accessToken(new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER, token,
                    instant(row.getAccessIssuedAt()), instant(row.getAccessExpiresAt()), split(row.getAccessScopes())))
                    : b.refreshToken(refreshToken(token, row))).build();
        }
        return switch ( type.getValue() ) {
            case OAuth2ParameterNames.CODE -> byCode(token, one("code_hash", hash));
            case OAuth2ParameterNames.REFRESH_TOKEN -> byRefreshToken(token, hash);
            case OAuth2ParameterNames.DEVICE_CODE -> byDeviceCode(token, one("device_code_hash", hash));
            default -> null;
        };
    }

    private OAuth2Authorization byCode(String code, OAuthAuthorization row) {
        if ( row == null ) {
            return null;
        }
        if ( Boolean.TRUE.equals(row.getCodeUsed()) ) {
            if ( ACTIVE.equals(row.getStatus()) ) {
                revoker.reused(row, "code");
            }
            return null;
        }
        if ( !APPROVED.equals(row.getStatus()) ) {
            return null;
        }
        OAuth2AuthorizationRequest request = OAuth2AuthorizationRequest.authorizationCode()
                .authorizationUri(resources.issuer() + OAuthServerConfig.AUTHORIZE)
                .clientId(row.getClientId()).redirectUri(row.getRedirectUri()).scopes(split(row.getScopes()))
                .additionalParameters(Map.of("code_challenge", row.getCodeChallenge(), "code_challenge_method", "S256"))
                .build();
        return builder(row).attribute(OAuth2AuthorizationRequest.class.getName(), request)
                .token(new OAuth2AuthorizationCode(code, instant(row.getApprovedAt()), instant(row.getCodeExpiresAt())))
                .build();
    }

    private OAuth2Authorization byRefreshToken(String token, String hash) {
        OAuthAuthorization row = one("refresh_hash", hash);
        if ( row != null ) {
            if ( !ACTIVE.equals(row.getStatus()) ) {
                return null;
            }
            // The framework expects the current access token next to it, of which only the hash is known
            return builder(row).refreshToken(refreshToken(token, row))
                    .accessToken(new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER, "-",
                            instant(row.getAccessIssuedAt()), instant(row.getAccessExpiresAt()), split(row.getAccessScopes())))
                    .build();
        }
        OAuthRefreshHistory old = historyMapper.selectById(hash);
        if ( old != null && old.getUsedAt().plus(REUSE_GRACE).isBefore(LocalDateTime.now()) ) {
            OAuthAuthorization stolen = mapper.selectById(old.getAuthorizationId());
            if ( stolen != null && ACTIVE.equals(stolen.getStatus()) ) {
                revoker.reused(stolen, "refresh_token");
            }
        }
        return null;
    }

    private OAuth2Authorization byDeviceCode(String token, OAuthAuthorization row) {
        if ( row == null ) {
            return null;
        }
        LocalDateTime now = LocalDateTime.now();
        if ( PENDING.equals(row.getStatus()) ) {
            boolean tooFast = row.getLastPolledAt() != null && row.getLastPolledAt().plus(POLL_INTERVAL).isAfter(now);
            mapper.update(null, new UpdateWrapper<OAuthAuthorization>().eq("id", row.getId()).set("last_polled_at", now));
            if ( tooFast ) {
                throw new OAuth2AuthenticationException(new OAuth2Error("slow_down"));
            }
        }
        boolean approved = APPROVED.equals(row.getStatus());
        // How the framework reads the state: user code used up = decided, device code used up = denied (or exchanged)
        OAuth2DeviceCode device = new OAuth2DeviceCode(token, instant(row.getCreatedAt()), instant(row.getExpiresAt()));
        OAuth2UserCode user = new OAuth2UserCode("-", instant(row.getCreatedAt()), instant(row.getExpiresAt()));
        return builder(row)
                .token(device, m -> m.put(OAuth2Authorization.Token.INVALIDATED_METADATA_NAME,
                        !approved && !PENDING.equals(row.getStatus())))
                .token(user, m -> m.put(OAuth2Authorization.Token.INVALIDATED_METADATA_NAME, !PENDING.equals(row.getStatus())))
                .build();
    }

    private OAuth2Authorization.Builder builder(OAuthAuthorization row) {
        RegisteredClient client = clients.findById(row.getClientRef());
        if ( client == null ) {
            throw new OAuth2AuthenticationException(OAuth2ErrorCodes.INVALID_CLIENT);
        }
        String name = row.getUsername() == null ? row.getClientId() : row.getUsername();
        return OAuth2Authorization.withRegisteredClient(client).id(row.getId()).principalName(name)
                .authorizationGrantType(new AuthorizationGrantType(row.getGrantType()))
                .authorizedScopes(split(row.getScopes()))
                .attribute(java.security.Principal.class.getName(),
                        UsernamePasswordAuthenticationToken.authenticated(name, null, List.of()))
                .attribute(RESOURCE, row.getResourceUri())
                .attribute(VERSION, row.getVersion());
    }

    private OAuth2RefreshToken refreshToken(String value, OAuthAuthorization row) {
        return new OAuth2RefreshToken(value, instant(row.getRefreshIssuedAt()), instant(row.getRefreshExpiresAt()));
    }

    private OAuthAuthorization one(String column, String hash) {
        return mapper.selectOne(new QueryWrapper<OAuthAuthorization>().eq(column, hash), false);
    }

    static OAuth2AuthenticationException invalidTarget() {
        return new OAuth2AuthenticationException(new OAuth2Error("invalid_target",
                "The requested resource is not available to this client.", null));
    }

    static Set<String> split(String scopes) {
        return scopes == null || scopes.isBlank() ? new LinkedHashSet<>()
                : new LinkedHashSet<>(List.of(scopes.trim().split(" +")));
    }

    private static Instant instant(LocalDateTime t) {
        return t.atZone(ZoneId.systemDefault()).toInstant();
    }

    private static LocalDateTime local(Instant t) {
        return LocalDateTime.ofInstant(t, ZoneId.systemDefault());
    }
}
