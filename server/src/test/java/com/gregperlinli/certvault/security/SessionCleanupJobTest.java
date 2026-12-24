package com.gregperlinli.certvault.security;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gregperlinli.certvault.config.properties.AuthProperties;
import com.gregperlinli.certvault.domain.entities.LoginRecord;
import com.gregperlinli.certvault.domain.entities.RefreshToken;
import com.gregperlinli.certvault.mapper.LoginRecordMapper;
import com.gregperlinli.certvault.mapper.RefreshTokenMapper;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * @author gregPerlinLi
 */
@SpringBootTest
@ActiveProfiles("ci")
class SessionCleanupJobTest {

    @Resource
    SessionCleanupJob job;
    @Resource
    LoginRecordMapper loginRecordMapper;
    @Resource
    RefreshTokenMapper refreshTokenMapper;
    @Resource
    AuthProperties authProperties;

    private String session(int daysAgo, boolean online) {
        LoginRecord r = new LoginRecord();
        r.setUuid(UUID.randomUUID().toString());
        r.setUid(1);
        r.setLoginTime(LocalDateTime.now().minusDays(daysAgo).minusHours(1));
        r.setOnline(online);
        loginRecordMapper.insert(r);
        return r.getUuid();
    }

    private void token(String session, LocalDateTime expiresAt, boolean used) {
        RefreshToken t = new RefreshToken();
        t.setTokenHash(UUID.randomUUID().toString());
        t.setFamily(session);
        t.setUid(1);
        t.setCreatedAt(LocalDateTime.now());
        t.setExpiresAt(expiresAt);
        t.setUsedAt(used ? LocalDateTime.now() : null);
        t.setRevoked(false);
        refreshTokenMapper.insert(t);
    }

    private LoginRecord find(String uuid) {
        return loginRecordMapper.selectOne(new QueryWrapper<LoginRecord>().eq("uuid", uuid));
    }

    @Test
    void endsSessionsThatRanOut() {
        LocalDateTime now = LocalDateTime.now();
        String active = session(1, true);
        token(active, now.plusDays(1), true);
        token(active, now.plusDays(1), false);
        String expired = session(1, true);
        token(expired, now.minusMinutes(1), false);
        String onlyUsed = session(1, true);
        token(onlyUsed, now.plusDays(1), true);
        job.endExpired();
        assertTrue(find(active).getOnline());
        assertFalse(find(expired).getOnline());
        assertFalse(find(onlyUsed).getOnline());
    }

    @Test
    void deletesOldEndedSessionsOnly() {
        int days = authProperties.getSession().getRetentionDays();
        assertEquals(90, days);
        String recent = session(days - 2, false);
        String old = session(days + 1, false);
        String oldButActive = session(days + 1, true);
        try {
            authProperties.getSession().setRetentionDays(0);
            assertEquals(0, job.purge());
            assertNotNull(find(old));
        } finally {
            authProperties.getSession().setRetentionDays(days);
        }
        assertTrue(job.purge() >= 1);
        assertNotNull(find(recent));
        assertNull(find(old));
        assertNotNull(find(oldButActive));
    }
}
