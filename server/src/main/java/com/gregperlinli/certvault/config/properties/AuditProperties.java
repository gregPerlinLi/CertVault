package com.gregperlinli.certvault.config.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Audit log properties
 *
 * @author gregPerlinLi
 * @since 2026-12-11
 */
@ConfigurationProperties(prefix = "audit")
@Data
@Component
public class AuditProperties {

    /**
     * Days to keep audit entries, 0 to keep forever
     */
    private int retentionDays = 180;

    /**
     * Also write every entry to stdout as a JSON line
     */
    private boolean stdout = true;

    /**
     * Cron expression of the retention cleanup job
     */
    private String cleanupCron = "0 30 3 * * *";

    /**
     * Repeated failed logins from the same IP for the same account within this window are merged
     */
    private Duration coalesceWindow = Duration.ofMinutes(1);

    /**
     * Maximum number of rows in one export
     */
    private int exportLimit = 100_000;
}
