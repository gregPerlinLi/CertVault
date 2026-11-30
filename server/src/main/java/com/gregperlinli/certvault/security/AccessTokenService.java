package com.gregperlinli.certvault.security;

import com.gregperlinli.certvault.config.properties.AuthProperties;
import com.gregperlinli.certvault.utils.AuthUtils;
import jakarta.annotation.Resource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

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

    private static final String REVOKED_SESSION_PREFIX = "auth:revoked-session:";

    @Resource
    JwtEncoder jwtEncoder;

    @Resource
    AuthProperties authProperties;

    @Resource
    StringRedisTemplate stringRedisTemplate;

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
                TokenScope.all()
        );
    }

    /**
     * Mark a session as revoked, so that the access tokens already issued for it are rejected
     *
     * @param sessionId login record UUID
     */
    public void revokeSession(String sessionId) {
        if ( sessionId == null ) {
            return;
        }
        Duration ttl = authProperties.getJwt().getAccessTokenTtl().plusMinutes(1);
        stringRedisTemplate.opsForValue().set(REVOKED_SESSION_PREFIX + sessionId, "1", ttl);
    }

    public boolean isSessionRevoked(String sessionId) {
        if ( sessionId == null ) {
            return true;
        }
        return Boolean.TRUE.equals(stringRedisTemplate.hasKey(REVOKED_SESSION_PREFIX + sessionId));
    }

    /**
     * Role name for logging
     */
    public static String roleName(Integer role) {
        return AuthUtils.roleIdToRoleName(role);
    }
}
