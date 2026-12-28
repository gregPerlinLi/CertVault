package com.gregperlinli.certvault.security;

import cn.hutool.http.useragent.UserAgent;
import cn.hutool.http.useragent.UserAgentUtil;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.gregperlinli.certvault.audit.AuditAction;
import com.gregperlinli.certvault.audit.AuditEvent;
import com.gregperlinli.certvault.audit.AuditRecorder;
import com.gregperlinli.certvault.audit.AuditTargetType;
import com.gregperlinli.certvault.config.properties.AuthProperties;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.entities.LoginRecord;
import com.gregperlinli.certvault.domain.entities.RefreshToken;
import com.gregperlinli.certvault.domain.entities.User;
import com.gregperlinli.certvault.domain.exception.LoginException;
import com.gregperlinli.certvault.mapper.LoginRecordMapper;
import com.gregperlinli.certvault.mapper.RefreshTokenMapper;
import com.gregperlinli.certvault.mapper.UserMapper;
import com.gregperlinli.certvault.utils.AuthUtils;
import com.gregperlinli.certvault.utils.IpUtils;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Login sessions: a session is a login record plus a family of rotating refresh tokens
 *
 * @author gregPerlinLi
 * @since 2026-11-30
 */
@Service
@Slf4j
public class AuthSessionService {

    /**
     * A rotated refresh token presented again within this window is treated as a concurrent
     * refresh (e.g. multiple tabs) instead of a replay.
     */
    private static final String REFRESH_COOKIE_PATH = "/api/v1/auth";

    @Resource
    RefreshTokenMapper refreshTokenMapper;

    @Resource
    LoginRecordMapper loginRecordMapper;

    @Resource
    UserMapper userMapper;

    @Resource
    AccessTokenService accessTokenService;

    @Resource
    AuthProperties authProperties;

    @Resource
    AuditRecorder auditRecorder;

    /**
     * Issued token pair
     *
     * @param accessToken  access token
     * @param refreshToken refresh token plaintext, null when it was not rotated
     * @param user         user
     * @param sessionId    login record UUID
     */
    public record IssuedTokens(String accessToken, String refreshToken, User user, String sessionId) {
    }

    /**
     * Start a new session for an authenticated user
     *
     * @param user    user
     * @param request request (for login record)
     * @param method  login method for the audit log (password or the OIDC provider id)
     * @return issued tokens
     */
    @Transactional(rollbackFor = Exception.class)
    public IssuedTokens createSession(User user, HttpServletRequest request, String method) {
        String sessionId = UUID.randomUUID().toString();
        String userAgent = request.getHeader("User-Agent");
        UserAgent ua = UserAgentUtil.parse(userAgent == null ? "" : userAgent);
        String browserName = ua.getBrowser().getName();
        if ( "Unknown".equals(browserName) && userAgent != null ) {
            if ( userAgent.contains("CertVaultCLIX/") ) {
                browserName = "CertVaultCLIX";
            } else if ( userAgent.contains("CertVaultCLI/") ) {
                browserName = "CertVaultCLI";
            }
        }
        String ip = IpUtils.getIpAddress();
        Map<String, String> location = IpUtils.getLocation(ip);

        LoginRecord loginRecord = new LoginRecord();
        loginRecord.setUuid(sessionId);
        loginRecord.setUid(user.getId());
        loginRecord.setIp(ip);
        loginRecord.setRegion(location.get("region"));
        loginRecord.setProvince(location.get("province"));
        loginRecord.setCity(location.get("city"));
        loginRecord.setBrowser(browserName);
        loginRecord.setOs(ua.getOs().getName());
        loginRecord.setPlatform(ua.getPlatform().getName());
        loginRecord.setLoginTime(LocalDateTime.now());
        loginRecord.setOnline(true);
        loginRecordMapper.insert(loginRecord);

        log.info("User: [{}|{}] login, session: {}, IP: {}, Browser: {}, OS: {}, Platform: {}",
                user.getUsername(), AuthUtils.roleIdToRoleName(user.getRole()), sessionId,
                ip, browserName, loginRecord.getOs(), loginRecord.getPlatform());

        String refreshToken = saveRefreshToken(user.getId(), sessionId);
        String accessToken = accessTokenService.issue(user.getId(), user.getUsername(), user.getRole(), sessionId);
        auditRecorder.record(AuditEvent.of(AuditAction.LOGIN)
                .actor(new AuditEvent.Actor(user.getId(), user.getUsername(), user.getRole(), sessionId))
                .target(AuditTargetType.SESSION, sessionId, browserName)
                .subject(user.getId())
                .detail("method", method));
        return new IssuedTokens(accessToken, refreshToken, user, sessionId);
    }

    /**
     * Rotate a refresh token
     *
     * @param rawRefreshToken refresh token plaintext
     * @return issued tokens
     * @throws LoginException when the refresh token is invalid
     */
    @Transactional(rollbackFor = Exception.class, noRollbackFor = LoginException.class)
    public IssuedTokens refresh(String rawRefreshToken) {
        if ( rawRefreshToken == null || rawRefreshToken.isBlank() ) {
            throw unauthorized("No refresh token.");
        }
        RefreshToken token = refreshTokenMapper.selectOne(
                new QueryWrapper<RefreshToken>().eq("token_hash", AuthUtils.sha256(rawRefreshToken))
        );
        LocalDateTime now = LocalDateTime.now();
        if ( token == null || Boolean.TRUE.equals(token.getRevoked()) || token.getExpiresAt().isBefore(now) ) {
            auditRefresh(AuditAction.REFRESH_REJECTED, token,
                    token == null ? "unknown" : Boolean.TRUE.equals(token.getRevoked()) ? "revoked" : "expired");
            throw unauthorized("Invalid refresh token.");
        }
        boolean rotate = true;
        if ( token.getUsedAt() != null ) {
            if ( token.getUsedAt().plus(authProperties.getRefreshToken().getReuseGrace()).isBefore(now) ) {
                log.warn("Refresh token reuse detected, revoking session: {}", token.getFamily());
                auditRefresh(AuditAction.REFRESH_REUSE, token, "reuse");
                revokeSession(token.getFamily());
                throw unauthorized("Invalid refresh token.");
            }
            rotate = false;
        }
        LoginRecord loginRecord = loginRecordMapper.selectOne(
                new QueryWrapper<LoginRecord>().eq("uuid", token.getFamily())
        );
        User user = userMapper.selectById(token.getUid());
        if ( loginRecord == null || !Boolean.TRUE.equals(loginRecord.getOnline())
                || user == null || Boolean.TRUE.equals(user.getDeleted()) ) {
            revokeSession(token.getFamily());
            throw unauthorized("Session has ended.");
        }
        String newRefreshToken = null;
        if ( rotate ) {
            // Conditional update guarantees that only one concurrent request rotates the token
            int updated = refreshTokenMapper.update(null, new UpdateWrapper<RefreshToken>()
                    .eq("id", token.getId())
                    .isNull("used_at")
                    .set("used_at", now));
            if ( updated == 1 ) {
                newRefreshToken = saveRefreshToken(user.getId(), token.getFamily());
            }
        }
        String accessToken = accessTokenService.issue(user.getId(), user.getUsername(), user.getRole(), token.getFamily());
        return new IssuedTokens(accessToken, newRefreshToken, user, token.getFamily());
    }

    /**
     * Find the session a refresh token belongs to
     *
     * @param rawRefreshToken refresh token plaintext
     * @return login record UUID, or null
     */
    public String findSession(String rawRefreshToken) {
        if ( rawRefreshToken == null || rawRefreshToken.isBlank() ) {
            return null;
        }
        RefreshToken token = refreshTokenMapper.selectOne(
                new QueryWrapper<RefreshToken>().eq("token_hash", AuthUtils.sha256(rawRefreshToken))
        );
        return token == null ? null : token.getFamily();
    }

    /**
     * End a session: revoke its refresh tokens, mark the login record offline and
     * reject its outstanding access tokens.
     *
     * @param sessionId login record UUID
     */
    public void revokeSession(String sessionId) {
        if ( sessionId == null ) {
            return;
        }
        refreshTokenMapper.update(null, new UpdateWrapper<RefreshToken>()
                .eq("family", sessionId)
                .eq("revoked", false)
                .set("revoked", true));
        loginRecordMapper.update(null, new UpdateWrapper<LoginRecord>()
                .eq("uuid", sessionId)
                .set("online", false));
        accessTokenService.revokeSession(sessionId);
    }

    /**
     * End all sessions of a user
     *
     * @param uid user ID
     * @return number of sessions that were online
     */
    public int revokeUserSessions(Integer uid) {
        return revokeUserSessions(uid, null);
    }

    /**
     * End the sessions of a user except one
     *
     * @param uid         user ID
     * @param keepSession login record UUID of the session that stays, or null to end all
     * @return number of ended sessions that were online
     */
    public int revokeUserSessions(Integer uid, String keepSession) {
        List<LoginRecord> online = loginRecordMapper.selectList(
                new QueryWrapper<LoginRecord>().eq("uid", uid).eq("online", true)
                        .ne(keepSession != null, "uuid", keepSession)
        );
        online.forEach(record -> revokeSession(record.getUuid()));
        refreshTokenMapper.update(null, new UpdateWrapper<RefreshToken>()
                .eq("uid", uid)
                .ne(keepSession != null, "family", keepSession)
                .eq("revoked", false)
                .set("revoked", true));
        return online.size();
    }

    /**
     * Write the refresh token cookie
     *
     * @param response     response
     * @param refreshToken refresh token plaintext
     */
    public void writeRefreshCookie(HttpServletResponse response, String refreshToken) {
        AuthProperties.RefreshToken cfg = authProperties.getRefreshToken();
        ResponseCookie cookie = ResponseCookie.from(cfg.getCookieName(), refreshToken)
                .httpOnly(true)
                .secure(cfg.isCookieSecure())
                .sameSite(cfg.getCookieSameSite())
                .path(REFRESH_COOKIE_PATH)
                .maxAge(cfg.getTtl())
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    /**
     * Remove the refresh token cookie
     *
     * @param response response
     */
    public void clearRefreshCookie(HttpServletResponse response) {
        AuthProperties.RefreshToken cfg = authProperties.getRefreshToken();
        ResponseCookie cookie = ResponseCookie.from(cfg.getCookieName(), "")
                .httpOnly(true)
                .secure(cfg.isCookieSecure())
                .sameSite(cfg.getCookieSameSite())
                .path(REFRESH_COOKIE_PATH)
                .maxAge(0)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    /**
     * Read the refresh token from the cookie
     *
     * @param request request
     * @return refresh token, or null
     */
    public String readRefreshCookie(HttpServletRequest request) {
        if ( request.getCookies() == null ) {
            return null;
        }
        String name = authProperties.getRefreshToken().getCookieName();
        for ( var cookie : request.getCookies() ) {
            if ( name.equals(cookie.getName()) ) {
                return cookie.getValue();
            }
        }
        return null;
    }

    private String saveRefreshToken(Integer uid, String family) {
        String raw = AuthUtils.randomToken(32);
        LocalDateTime now = LocalDateTime.now();
        RefreshToken token = new RefreshToken();
        token.setTokenHash(AuthUtils.sha256(raw));
        token.setFamily(family);
        token.setUid(uid);
        token.setCreatedAt(now);
        token.setExpiresAt(now.plus(authProperties.getRefreshToken().getTtl()));
        token.setRevoked(false);
        refreshTokenMapper.insert(token);
        return raw;
    }

    private void auditRefresh(AuditAction action, RefreshToken token, String reason) {
        AuditEvent event = AuditEvent.of(action)
                .failed(ResultStatusCodeConstant.UNAUTHORIZED.getResultCode(), "Invalid refresh token.")
                .detail("reason", reason);
        if ( token != null ) {
            User user = userMapper.selectById(token.getUid());
            event.actor(new AuditEvent.Actor(token.getUid(), user == null ? null : user.getUsername(),
                            user == null ? null : user.getRole(), token.getFamily()))
                    .target(AuditTargetType.SESSION, token.getFamily(), null)
                    .subject(token.getUid());
        } else {
            event.actor(new AuditEvent.Actor(null, null, null, null));
        }
        auditRecorder.record(event);
    }

    private static LoginException unauthorized(String msg) {
        return new LoginException(ResultStatusCodeConstant.UNAUTHORIZED.getResultCode(), msg);
    }
}
