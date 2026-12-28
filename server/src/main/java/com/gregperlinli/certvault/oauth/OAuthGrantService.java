package com.gregperlinli.certvault.oauth;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.gregperlinli.certvault.audit.AuditAction;
import com.gregperlinli.certvault.audit.AuditEvent;
import com.gregperlinli.certvault.audit.AuditRecorder;
import com.gregperlinli.certvault.audit.AuditTargetType;
import com.gregperlinli.certvault.config.properties.OAuthServerProperties;
import com.gregperlinli.certvault.constant.AccountTypeConstant;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.dto.PageDTO;
import com.gregperlinli.certvault.domain.entities.OAuthAuthorization;
import com.gregperlinli.certvault.domain.entities.OAuthRefreshHistory;
import com.gregperlinli.certvault.domain.entities.User;
import com.gregperlinli.certvault.domain.exception.ParamValidateException;
import com.gregperlinli.certvault.mapper.OAuthAuthorizationMapper;
import com.gregperlinli.certvault.mapper.OAuthRefreshHistoryMapper;
import com.gregperlinli.certvault.mapper.UserMapper;
import com.gregperlinli.certvault.security.CertVaultAuthenticationToken;
import com.gregperlinli.certvault.security.CertVaultPrincipal;
import com.gregperlinli.certvault.security.TokenPermission;
import com.gregperlinli.certvault.security.TokenScope;
import com.gregperlinli.certvault.utils.AuthUtils;
import com.gregperlinli.certvault.utils.SchedulerLock;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;

/**
 * The user's side of OAuth: agreeing to requests, device codes, authorized applications, and authenticating
 * requests with access tokens
 *
 * @author gregPerlinLi
 * @since 2026-12-23
 */
@Service
@Slf4j
public class OAuthGrantService {

    public static final String ACCESS_PREFIX = "cvo_";

    private static final Duration CODE_TTL = Duration.ofMinutes(2);

    private static final int DEVICE_ATTEMPTS = 10;

    @Resource
    OAuthAuthorizationMapper mapper;

    @Resource
    OAuthRefreshHistoryMapper historyMapper;

    @Resource
    UserMapper userMapper;

    @Resource
    OAuthServerProperties properties;

    @Resource
    OAuthResources resources;

    @Resource
    OAuthGrantStore store;

    @Resource
    OAuthClients clients;

    @Resource
    OAuthRevoker revoker;

    @Resource
    AuditRecorder auditRecorder;

    @Resource
    SchedulerLock schedulerLock;

    private final WindowLimiter deviceAttempts = new WindowLimiter(Duration.ofMinutes(10));

    /**
     * A request waiting for the user
     *
     * @param clientHost   host of the metadata document, null when the client only stated its name
     * @param redirectHost where the response goes, null for device codes
     * @param local        the response goes to a program on the user's computer
     * @param scopes       requested permissions this account can grant
     */
    public record Request(String clientName, boolean official, String clientHost, String redirectUri, String redirectHost,
                          boolean local, boolean device, String resource, List<String> scopes, String requestIp,
                          LocalDateTime createdAt, LocalDateTime expiresAt) {
    }

    /**
     * An authorized application
     */
    public record App(String id, String clientName, boolean official, String clientHost, String owner, String resource,
                      List<String> scopes, String requestIp, LocalDateTime authorizedAt, LocalDateTime lastUsedAt,
                      LocalDateTime expiresAt) {
    }

    // ---- requests ----

    /** Store a validated authorization request; the ticket identifies it on the consent page */
    String start(RegisteredClient client, String resource, Collection<String> scopes, String redirectUri, String state,
                 String codeChallenge, HttpServletRequest request) {
        String ticket = AuthUtils.randomToken(32);
        OAuthAuthorization row = store.pending(client, AuthorizationGrantType.AUTHORIZATION_CODE, resource, scopes, request);
        row.setRedirectUri(redirectUri);
        row.setClientState(state);
        row.setCodeChallenge(codeChallenge);
        row.setStateHash(AuthUtils.sha256(ticket));
        mapper.insert(row);
        return ticket;
    }

    public Request request(String username, String ticket) {
        return describe(pending("state_hash", AuthUtils.sha256(ticket)), user(username));
    }

    /**
     * Agree to a request
     *
     * @return URL that takes the browser back to the application
     */
    public String approve(String username, String ticket, Set<String> scopes) {
        OAuthAuthorization row = pending("state_hash", AuthUtils.sha256(ticket));
        String code = AuthUtils.randomToken(32);
        LocalDateTime now = LocalDateTime.now();
        decide(row, user(username), scopes, u -> u.set("code_hash", AuthUtils.sha256(code))
                .set("code_expires_at", now.plus(CODE_TTL)));
        return response(row, Map.of("code", code));
    }

    public String deny(String username, String ticket) {
        OAuthAuthorization row = pending("state_hash", AuthUtils.sha256(ticket));
        refuse(row, user(username));
        return response(row, Map.of("error", "access_denied"));
    }

    public Request device(String username, String userCode) {
        return describe(devicePending(username, userCode), user(username));
    }

    public void approveDevice(String username, String userCode, Set<String> scopes) {
        decide(devicePending(username, userCode), user(username), scopes, u -> { });
    }

    public void denyDevice(String username, String userCode) {
        refuse(devicePending(username, userCode), user(username));
    }

    private OAuthAuthorization devicePending(String username, String userCode) {
        if ( deviceAttempts.exhausted(username, DEVICE_ATTEMPTS) ) {
            throw new ParamValidateException(429, "Too many wrong codes, try again in a few minutes.");
        }
        String letters = userCode == null ? "" : userCode.toUpperCase(Locale.ROOT).replaceAll("[^A-Z]", "");
        try {
            if ( letters.length() != 8 ) {
                throw gone();
            }
            return pending("user_code_hash", AuthUtils.sha256(letters.substring(0, 4) + "-" + letters.substring(4)));
        } catch ( ParamValidateException e ) {
            deviceAttempts.allow(username, DEVICE_ATTEMPTS);
            throw e;
        }
    }

    private OAuthAuthorization pending(String column, String hash) {
        OAuthAuthorization row = properties.isEnabled()
                ? mapper.selectOne(new QueryWrapper<OAuthAuthorization>().eq(column, hash), false) : null;
        if ( row == null || !OAuthGrantStore.PENDING.equals(row.getStatus())
                || row.getExpiresAt().isBefore(LocalDateTime.now()) ) {
            throw gone();
        }
        return row;
    }

    private void decide(OAuthAuthorization row, User user, Set<String> scopes,
                        java.util.function.Consumer<UpdateWrapper<OAuthAuthorization>> more) {
        Set<String> offered = new LinkedHashSet<>(grantable(row, user));
        if ( scopes == null || scopes.isEmpty() || !offered.containsAll(scopes) ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(),
                    "Choose at least one of the requested permissions.");
        }
        offered.retainAll(scopes);
        UpdateWrapper<OAuthAuthorization> u = claim(row).set("status", OAuthGrantStore.APPROVED)
                .set("uid", user.getId()).set("username", user.getUsername())
                .set("scopes", String.join(" ", offered)).set("approved_at", LocalDateTime.now());
        more.accept(u);
        if ( mapper.update(null, u) != 1 ) {
            throw gone();
        }
        auditRecorder.record(AuditEvent.of(AuditAction.OAUTH_AUTHORIZE)
                .target(AuditTargetType.APP, row.getId(), row.getClientName()).subject(user.getId())
                .detail("clientId", row.getClientId()).detail("resource", row.getResourceUri())
                .detail("scopes", String.join(" ", offered)).detail("grant", row.getGrantType()));
    }

    private void refuse(OAuthAuthorization row, User user) {
        if ( mapper.update(null, claim(row).set("status", OAuthGrantStore.DENIED)) != 1 ) {
            throw gone();
        }
        auditRecorder.record(AuditEvent.of(AuditAction.OAUTH_DENY)
                .target(AuditTargetType.APP, row.getId(), row.getClientName()).subject(user.getId())
                .detail("clientId", row.getClientId()));
    }

    /** Only one decision wins */
    private static UpdateWrapper<OAuthAuthorization> claim(OAuthAuthorization row) {
        return new UpdateWrapper<OAuthAuthorization>().eq("id", row.getId()).eq("version", row.getVersion())
                .eq("status", OAuthGrantStore.PENDING).set("version", row.getVersion() + 1);
    }

    private static List<String> grantable(OAuthAuthorization row, User user) {
        return OAuthGrantStore.split(row.getRequestedScopes()).stream().map(TokenPermission::of)
                .filter(p -> p != null && user.getRole() >= p.minRole().getAccountType())
                .sorted().map(TokenPermission::getValue).toList();
    }

    private Request describe(OAuthAuthorization row, User user) {
        boolean device = AuthorizationGrantType.DEVICE_CODE.getValue().equals(row.getGrantType());
        URI redirect = row.getRedirectUri() == null ? null : URI.create(row.getRedirectUri());
        return new Request(row.getClientName(), OAuthResources.official(row.getClientId()), clientHost(row.getClientId()),
                row.getRedirectUri(), redirect == null ? null : redirect.getAuthority(),
                RedirectUris.local(row.getRedirectUri()), device, row.getResourceUri(), grantable(row, user),
                row.getRequestIp(), row.getCreatedAt(), row.getExpiresAt());
    }

    /** Authorization response with the issuer (RFC 9207) */
    private String response(OAuthAuthorization row, Map<String, String> params) {
        return respond(row.getRedirectUri(), row.getClientState(), params);
    }

    String respond(String redirectUri, String state, Map<String, String> params) {
        Map<String, String> all = new LinkedHashMap<>(params);
        if ( state != null && !state.isEmpty() ) {
            all.put("state", state);
        }
        all.put("iss", resources.issuer());
        StringBuilder sb = new StringBuilder(redirectUri);
        char separator = redirectUri.contains("?") ? '&' : '?';
        for ( var e : all.entrySet() ) {
            sb.append(separator).append(e.getKey()).append('=').append(URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8));
            separator = '&';
        }
        return sb.toString();
    }

    // ---- authorized applications ----

    public PageDTO<App> list(String username, String keyword, int page, int limit) {
        QueryWrapper<OAuthAuthorization> q = new QueryWrapper<OAuthAuthorization>().eq("status", OAuthGrantStore.ACTIVE)
                .gt("expires_at", LocalDateTime.now());
        if ( username != null ) {
            q.eq("uid", user(username).getId());
        }
        if ( keyword != null && !keyword.isBlank() ) {
            q.and(w -> w.like("client_name", keyword.trim()).or().like("username", keyword.trim()));
        }
        Page<OAuthAuthorization> r = mapper.selectPage(new Page<>(Math.max(1, page), Math.clamp(limit, 1, 100)),
                q.orderByDesc("approved_at").orderByAsc("id"));
        return new PageDTO<>(r.getTotal(), r.getRecords().stream().map(a -> new App(a.getId(), a.getClientName(),
                OAuthResources.official(a.getClientId()), clientHost(a.getClientId()), a.getUsername(),
                a.getResourceUri(), List.copyOf(OAuthGrantStore.split(a.getScopes())), a.getRequestIp(),
                a.getApprovedAt(), a.getLastUsedAt(), a.getExpiresAt())).toList());
    }

    /**
     * Revoke an authorization
     *
     * @param username owner, null for any (superadmins)
     */
    public boolean revoke(String username, String id) {
        OAuthAuthorization row = mapper.selectById(id);
        if ( row == null || (username != null && !user(username).getId().equals(row.getUid())) ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(),
                    "The authorized application does not exist.");
        }
        return revoker.end(id);
    }

    /** Revoke everything a deleted user authorized */
    public void revokeUser(Integer uid) {
        mapper.selectList(new QueryWrapper<OAuthAuthorization>().select("id").eq("uid", uid)
                        .in("status", OAuthGrantStore.APPROVED, OAuthGrantStore.ACTIVE))
                .forEach(a -> revoker.end(a.getId()));
    }

    // ---- access tokens ----

    /**
     * Authenticate a request with an OAuth access token
     *
     * @param token raw token
     * @param mcp   whether the request is for the MCP endpoint, else the REST API
     * @return null when the token is not valid for this resource
     */
    public CertVaultAuthenticationToken authenticate(String token, boolean mcp) {
        if ( !properties.isEnabled() ) {
            return null;
        }
        OAuthAuthorization row = mapper.selectOne(new QueryWrapper<OAuthAuthorization>()
                .eq("access_hash", AuthUtils.sha256(token)).eq("status", OAuthGrantStore.ACTIVE), false);
        LocalDateTime now = LocalDateTime.now();
        if ( row == null || row.getAccessExpiresAt().isBefore(now)
                || !row.getResourceUri().equals(mcp ? resources.mcp() : resources.api()) ) {
            return null;
        }
        User user = userMapper.selectById(row.getUid());
        if ( user == null || Boolean.TRUE.equals(user.getDeleted()) ) {
            return null;
        }
        // Never more than the account's current role allows
        Set<String> permissions = new LinkedHashSet<>();
        Set<String> scopes = new LinkedHashSet<>();
        for ( String s : OAuthGrantStore.split(row.getAccessScopes()) ) {
            TokenPermission p = TokenPermission.of(s);
            if ( p != null && user.getRole() >= p.minRole().getAccountType() ) {
                permissions.add(s);
                scopes.add(p.scope().getValue());
            }
        }
        Integer role = scopes.contains(TokenScope.ADMIN.getValue()) ? user.getRole() : AccountTypeConstant.USER.getAccountType();
        List<GrantedAuthority> authorities = new ArrayList<>();
        authorities.add(new SimpleGrantedAuthority("ROLE_" + AuthUtils.roleIdToRoleName(role)));
        scopes.forEach(s -> authorities.add(new SimpleGrantedAuthority("SCOPE_" + s)));
        if ( row.getLastUsedAt() == null || row.getLastUsedAt().plusMinutes(1).isBefore(now) ) {
            mapper.update(null, new UpdateWrapper<OAuthAuthorization>().eq("id", row.getId()).set("last_used_at", now));
        }
        return new CertVaultAuthenticationToken(new CertVaultPrincipal(user.getId(), user.getUsername(), role, null, null,
                scopes, permissions, new CertVaultPrincipal.OAuthApp(row.getId(), row.getClientName(),
                OAuthResources.official(row.getClientId()))), authorities);
    }

    @Scheduled(cron = "${oauth-server.cleanup-cron:0 25 * * * *}")
    public void cleanup() {
        if ( properties.isEnabled() ) {
            schedulerLock.runExclusively("oauth-cleanup", Duration.ofMinutes(30), this::purge);
        }
    }

    void purge() {
        LocalDateTime now = LocalDateTime.now();
        int grants = mapper.delete(new QueryWrapper<OAuthAuthorization>().lt("expires_at", now.minusDays(1)));
        historyMapper.delete(new QueryWrapper<OAuthRefreshHistory>().lt("expires_at", now));
        int removed = clients.cleanup();
        if ( grants + removed > 0 ) {
            log.info("OAuth cleanup: {} ended authorizations, {} unused clients", grants, removed);
        }
    }

    private static String clientHost(String clientId) {
        return clientId.startsWith("https://") ? URI.create(clientId).getHost() : null;
    }

    private User user(String username) {
        User user = userMapper.selectOne(new QueryWrapper<User>().eq("username", username).eq("deleted", false));
        if ( user == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The user does not exist.");
        }
        return user;
    }

    private static ParamValidateException gone() {
        return new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(),
                "This request does not exist, has expired, or was already answered.");
    }
}
