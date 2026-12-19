package com.gregperlinli.certvault.security;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gregperlinli.certvault.config.properties.AuthProperties;
import com.gregperlinli.certvault.domain.entities.LoginRecord;
import com.gregperlinli.certvault.mapper.LoginRecordMapper;
import com.gregperlinli.certvault.utils.AuthUtils;
import jakarta.annotation.Resource;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Issue access tokens and track revoked sessions
 *
 * @author gregPerlinLi
 * @since 2026-11-30
 */
@Component
public class AccessTokenService {

    public static final String CLAIM_UID = "uid";
    public static final String CLAIM_ROLE = "role";
    public static final String CLAIM_SESSION = "sid";

    /**
     * How long a session state read from the database is trusted. Revocations on this node apply
     * immediately; revocations on other nodes apply within this window.
     */
    private static final long SESSION_STATE_TTL_MILLIS = 5_000L;

    private static final int SESSION_STATE_MAX_ENTRIES = 10_000;

    private record SessionState(boolean online, long checkedAt) {
    }

    private final Map<String, SessionState> sessionStates = new ConcurrentHashMap<>();

    @Resource
    JwtEncoder jwtEncoder;

    @Resource
    AuthProperties authProperties;

    @Resource
    LoginRecordMapper loginRecordMapper;

    /**
     * Issue a signed access token
     *
     * @param uid       user ID
     * @param username  username
     * @param role      role ID
     * @param sessionId login record UUID
     * @return encoded JWT
     */
    public String issue(Integer uid, String username, Integer role, String sessionId) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(authProperties.getJwt().getIssuer())
                .subject(username)
                .issuedAt(now)
                .expiresAt(now.plus(authProperties.getJwt().getAccessTokenTtl()))
                .id(UUID.randomUUID().toString())
                .claim(CLAIM_UID, uid)
                .claim(CLAIM_ROLE, role)
                .claim(CLAIM_SESSION, sessionId)
                .build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).type("JWT").build();
        return jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    public long expiresInSeconds() {
        return authProperties.getJwt().getAccessTokenTtl().toSeconds();
    }

    /**
     * Convert a validated JWT to a principal
     *
     * @param jwt decoded JWT
     * @return principal
     */
    public CertVaultPrincipal toPrincipal(Jwt jwt) {
        Number uid = jwt.getClaim(CLAIM_UID);
        Number role = jwt.getClaim(CLAIM_ROLE);
        return new CertVaultPrincipal(
                uid == null ? null : uid.intValue(),
                jwt.getSubject(),
                role == null ? null : role.intValue(),
                jwt.getClaimAsString(CLAIM_SESSION),
                null,
                TokenScope.all(),
                java.util.Set.of()
        );
    }

    /**
     * Mark a session as revoked, so that the access tokens already issued for it are rejected.
     * The login record must already be marked offline.
     *
     * @param sessionId login record UUID
     */
    public void revokeSession(String sessionId) {
        if ( sessionId == null ) {
            return;
        }
        sessionStates.put(sessionId, new SessionState(false, System.currentTimeMillis()));
    }

    /**
     * Whether a session has ended, based on the online state of its login record
     *
     * @param sessionId login record UUID
     * @return {@code true} if the session is no longer online
     */
    public boolean isSessionRevoked(String sessionId) {
        if ( sessionId == null ) {
            return true;
        }
        long now = System.currentTimeMillis();
        SessionState state = sessionStates.get(sessionId);
        if ( state == null || now - state.checkedAt() > SESSION_STATE_TTL_MILLIS ) {
            if ( sessionStates.size() >= SESSION_STATE_MAX_ENTRIES ) {
                sessionStates.values().removeIf(s -> now - s.checkedAt() > SESSION_STATE_TTL_MILLIS);
            }
            boolean online = loginRecordMapper.exists(new QueryWrapper<LoginRecord>()
                    .eq("uuid", sessionId)
                    .eq("online", true));
            state = new SessionState(online, now);
            sessionStates.put(sessionId, state);
        }
        return !state.online();
    }

    /**
     * Role name for logging
     */
    public static String roleName(Integer role) {
        return AuthUtils.roleIdToRoleName(role);
    }
}
