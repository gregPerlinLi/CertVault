package com.gregperlinli.certvault.audit;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gregperlinli.certvault.config.properties.AuditProperties;
import com.gregperlinli.certvault.domain.entities.AuditLog;
import com.gregperlinli.certvault.mapper.AuditLogMapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Deletes audit entries older than the retention period, in batches
 *
 * @author gregPerlinLi
 * @since 2026-12-11
 */
@Component
@Slf4j
public class AuditRetentionJob {

    static final int BATCH = 5000;

    @Resource
    AuditLogMapper auditLogMapper;

    @Resource
    AuditProperties auditProperties;

    @Resource
    com.gregperlinli.certvault.utils.SchedulerLock schedulerLock;

    @Scheduled(cron = "${audit.cleanup-cron:0 30 3 * * *}")
    public void scheduled() {
        // Only one replica cleans up; the lock is held for an hour so replicas firing a little later skip
        schedulerLock.runExclusively("audit-retention", java.time.Duration.ofHours(1), this::purge);
    }

    /**
     * Delete expired entries
     *
     * @return number of deleted entries
     */
    public long purge() {
        int days = auditProperties.getRetentionDays();
        if ( days <= 0 ) {
            return 0;
        }
        LocalDateTime cutoff = LocalDateTime.now().minusDays(days);
        long total = 0;
        try {
            while ( true ) {
                List<Object> ids = auditLogMapper.selectObjs(new QueryWrapper<AuditLog>()
                        .select("id")
                        .lt("created_at", cutoff)
                        .orderByAsc("id")
                        .last("LIMIT " + BATCH));
                if ( ids.isEmpty() ) {
                    break;
                }
                total += auditLogMapper.deleteByIds(ids);
                if ( ids.size() < BATCH ) {
                    break;
                }
            }
        } catch ( Exception e ) {
            log.error("Audit retention cleanup failed after {} entries: {}", total, e.getMessage(), e);
        }
        if ( total > 0 ) {
            log.info("Audit retention: deleted {} entries older than {} days", total, days);
        }
        return total;
    }
}
