package com.gregperlinli.certvault;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gregperlinli.certvault.audit.AuditRecorder;
import com.gregperlinli.certvault.audit.AuditStore;
import com.gregperlinli.certvault.audit.AuditTargets;
import com.gregperlinli.certvault.config.properties.AuditProperties;
import com.gregperlinli.certvault.domain.entities.AuditLog;
import com.gregperlinli.certvault.mapper.AuditLogMapper;
import com.gregperlinli.certvault.security.CookieAuthorizationRequestRepository;
import com.gregperlinli.certvault.utils.SchedulerLock;
import jakarta.annotation.Resource;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Behaviour that has to hold when several replicas share one database
 *
 * @author gregPerlinLi
 */
@SpringBootTest
@ActiveProfiles("ci")
class MultiReplicaTest {

    @Resource
    com.gregperlinli.certvault.mapper.SchedulerLockMapper lockMapper;

    @Resource
    AuditRecorder auditRecorder;

    @Resource
    AuditStore auditStore;

    @Resource
    AuditTargets auditTargets;

    @Resource
    AuditProperties auditProperties;

    @Resource
    AuditLogMapper auditLogMapper;

    @Resource
    byte[] cookieEncryptionKey;

    /** A second recorder with its own in-memory state, as another replica would have */
    private AuditRecorder otherReplica() {
        AuditRecorder r = new AuditRecorder();
        ReflectionTestUtils.setField(r, "auditStore", auditStore);
        ReflectionTestUtils.setField(r, "auditTargets", auditTargets);
        ReflectionTestUtils.setField(r, "auditProperties", auditProperties);
        return r;
    }

    @Test
    void loginFailuresMergeAcrossReplicas() throws Exception {
        String account = "mr" + UUID.randomUUID().toString().substring(0, 8);
        AuditRecorder b = otherReplica();
        // Alternate replicas, like a round-robin load balancer
        for (int i = 0; i < 6; i++) {
            AuditRecorder r = i % 2 == 0 ? auditRecorder : b;
            r.loginFailed(account, "Bad credentials", "password");
            r.flush();
        }
        b.shutdown();
        List<AuditLog> entries = auditLogMapper.selectList(new QueryWrapper<AuditLog>()
                .eq("action", "LOGIN_FAILED").eq("target_id", account));
        assertEquals(1, entries.size(), "one merged entry for the burst");
        assertEquals(6, new ObjectMapper().readTree(entries.getFirst().getDetail()).get("count").asInt());
    }

    @Test
    void onlyOneReplicaRunsAScheduledJob() throws Exception {
        String job = "test-" + UUID.randomUUID();
        // Four replicas fire at the same moment
        SchedulerLock[] replicas = new SchedulerLock[4];
        for (int i = 0; i < replicas.length; i++) {
            replicas[i] = new SchedulerLock(lockMapper);
        }
        AtomicInteger runs = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(replicas.length);
        List<Future<Boolean>> results = new java.util.ArrayList<>();
        for (SchedulerLock lock : replicas) {
            results.add(pool.submit(() -> {
                start.await();
                return lock.runExclusively(job, Duration.ofMinutes(5), runs::incrementAndGet);
            }));
        }
        start.countDown();
        int ran = 0;
        for (Future<Boolean> f : results) {
            ran += f.get(10, TimeUnit.SECONDS) ? 1 : 0;
        }
        pool.shutdown();
        assertEquals(1, ran);
        assertEquals(1, runs.get());
        // Still held: a replica firing a little later skips too
        assertFalse(new SchedulerLock(lockMapper).runExclusively(job, Duration.ofMinutes(5), runs::incrementAndGet));
        // Once expired the next run proceeds
        lockMapper.updateById(new com.gregperlinli.certvault.domain.entities.SchedulerLockRow(
                job, java.time.LocalDateTime.now().minusSeconds(1), "test"));
        assertTrue(new SchedulerLock(lockMapper).runExclusively(job, Duration.ofMinutes(5), runs::incrementAndGet));
        assertEquals(2, runs.get());
    }

    @Test
    void oidcLoginStateWorksOnAnyReplica() {
        // Replica A starts the login, replica B gets the callback; both derive the same key
        CookieAuthorizationRequestRepository a = new CookieAuthorizationRequestRepository(cookieEncryptionKey, false);
        CookieAuthorizationRequestRepository b = new CookieAuthorizationRequestRepository(cookieEncryptionKey.clone(), false);
        OAuth2AuthorizationRequest req = OAuth2AuthorizationRequest.authorizationCode()
                .authorizationUri("https://idp.example/auth")
                .clientId("cert-vault")
                .redirectUri("https://cv.example/api/v1/auth/oauth/callback/oidc")
                .scopes(Set.of("openid", "profile"))
                .state("s-123")
                .attributes(Map.of("registration_id", "oidc", "nonce", "n-1", "code_verifier", "v-1"))
                .additionalParameters(Map.of("nonce", "hashed-n-1"))
                .authorizationRequestUri("https://idp.example/auth?state=s-123")
                .build();
        MockHttpServletResponse started = new MockHttpServletResponse();
        a.saveAuthorizationRequest(req, new MockHttpServletRequest(), started);
        String setCookie = started.getHeader("Set-Cookie");
        assertNotNull(setCookie);
        assertTrue(setCookie.contains("HttpOnly") && setCookie.contains("SameSite=Lax"));
        String value = setCookie.substring(setCookie.indexOf('=') + 1, setCookie.indexOf(';'));
        assertFalse(value.contains("idp.example"), "the cookie is encrypted");

        MockHttpServletRequest callback = new MockHttpServletRequest("GET", "/api/v1/auth/oauth/callback/oidc");
        callback.setParameter("state", "s-123");
        callback.setCookies(new Cookie(CookieAuthorizationRequestRepository.COOKIE_NAME, value));
        MockHttpServletResponse finished = new MockHttpServletResponse();
        OAuth2AuthorizationRequest loaded = b.removeAuthorizationRequest(callback, finished);
        assertNotNull(loaded);
        assertEquals(req.getState(), loaded.getState());
        assertEquals(req.getRedirectUri(), loaded.getRedirectUri());
        assertEquals(req.getScopes(), loaded.getScopes());
        assertEquals("v-1", loaded.getAttribute("code_verifier"));
        assertEquals("oidc", loaded.getAttribute("registration_id"));
        assertTrue(finished.getHeader("Set-Cookie").contains("Max-Age=0"), "the cookie is cleared");

        // Wrong state, tampered value, or a different key are all rejected
        callback.setParameter("state", "other");
        assertNull(b.loadAuthorizationRequest(callback));
        callback.setParameter("state", "s-123");
        char[] chars = value.toCharArray();
        chars[chars.length / 2] = chars[chars.length / 2] == 'A' ? 'B' : 'A';
        callback.setCookies(new Cookie(CookieAuthorizationRequestRepository.COOKIE_NAME, new String(chars)));
        assertNull(b.loadAuthorizationRequest(callback));
        byte[] otherKey = new byte[32];
        callback.setCookies(new Cookie(CookieAuthorizationRequestRepository.COOKIE_NAME, value));
        assertNull(new CookieAuthorizationRequestRepository(otherKey, false).loadAuthorizationRequest(callback));
    }
}
