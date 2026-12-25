package com.gregperlinli.certvault.security;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.gregperlinli.certvault.config.properties.AuthProperties;
import com.gregperlinli.certvault.domain.entities.LoginRecord;
import com.gregperlinli.certvault.domain.entities.RefreshToken;
import com.gregperlinli.certvault.mapper.LoginRecordMapper;
import com.gregperlinli.certvault.mapper.RefreshTokenMapper;
import com.gregperlinli.certvault.utils.QueryUtils;
import com.gregperlinli.certvault.utils.SchedulerLock;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Ends sessions that ran out, and deletes expired refresh tokens and old login records
 *
 * @author gregPerlinLi
 * @since 2026-12-24
 */
@Component
@Slf4j
public class SessionCleanupJob {

    private static final int BATCH = 5000;

    @Resource
    LoginRecordMapper loginRecordMapper;

    @Resource
    RefreshTokenMapper refreshTokenMapper;

    @Resource
    PasskeyService passkeyService;

    @Resource
    AuthProperties authProperties;

    @Resource
    SchedulerLock schedulerLock;

    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        scheduled();
    }

    @Scheduled(cron = "${auth.session.cleanup-cron:0 45 * * * *}")
    public void scheduled() {
        schedulerLock.runExclusively("session-cleanup", Duration.ofMinutes(30), () -> {
            try {
                int ended = endExpired();
                int tokens = refreshTokenMapper.delete(new QueryWrapper<RefreshToken>()
                        .lt("expires_at", LocalDateTime.now().minusDays(1)));
                passkeyService.cleanup();
                long records = purge();
                if ( ended + tokens + records > 0 ) {
                    log.info("Session cleanup: {} sessions ended, {} refresh tokens and {} login records deleted",
                            ended, tokens, records);
                }
            } catch ( Exception e ) {
                log.error("Session cleanup failed: {}", e.getMessage(), e);
            }
        });
    }

    /**
     * Set sessions without a usable refresh token offline
     *
     * @return number of sessions ended
     */
    public int endExpired() {
        LocalDateTime now = LocalDateTime.now();
        return loginRecordMapper.update(new UpdateWrapper<LoginRecord>()
                .eq("online", true)
                // Not sessions being created right now
                .lt("login_time", now.minusMinutes(5))
                .notExists("SELECT 1 FROM " + QueryUtils.table(RefreshToken.class) + " t WHERE t.family = "
                        + QueryUtils.table(LoginRecord.class) + ".uuid AND t.revoked = {0} AND t.used_at IS NULL "
                        + "AND t.expires_at > {1}", false, now)
                .set("online", false));
    }

    /**
     * Delete records of ended sessions older than the retention period; sessions still online are kept
     *
     * @return number of deleted records
     */
    public long purge() {
        int days = authProperties.getSession().getRetentionDays();
        if ( days <= 0 ) {
            return 0;
        }
        LocalDateTime cutoff = LocalDateTime.now().minusDays(days);
        long total = 0;
        List<Object> ids;
        do {
            ids = loginRecordMapper.selectObjs(new QueryWrapper<LoginRecord>().select("id")
                    .eq("online", false).lt("login_time", cutoff).orderByAsc("id").last("LIMIT " + BATCH));
            if ( !ids.isEmpty() ) {
                total += loginRecordMapper.deleteByIds(ids);
            }
        } while ( ids.size() == BATCH );
        return total;
    }
}
