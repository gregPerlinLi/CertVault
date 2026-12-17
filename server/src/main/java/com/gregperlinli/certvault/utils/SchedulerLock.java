package com.gregperlinli.certvault.utils;

import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.gregperlinli.certvault.domain.entities.SchedulerLockRow;
import com.gregperlinli.certvault.mapper.SchedulerLockMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

import java.lang.management.ManagementFactory;
import java.net.InetAddress;
import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Lets only one replica run a scheduled job, using a row in {@code scheduler_lock}.
 * <p>
 * A replica takes the lock with an atomic conditional update (or the first insert) and holds it until
 * {@code lockedUntil}; it is not released early, so other replicas whose clock fires a little later skip
 * the same run. If the holder dies the lock simply expires.
 *
 * @author gregPerlinLi
 * @since 2026-12-17
 */
@Slf4j
@Component
public class SchedulerLock {

    private final SchedulerLockMapper mapper;
    private final String instance;

    public SchedulerLock(SchedulerLockMapper mapper) {
        this.mapper = mapper;
        this.instance = instanceName();
    }

    /**
     * Run the task if this replica gets the lock
     *
     * @param name    job name
     * @param holdFor how long to keep the lock; longer than the job takes and than clock skew between replicas
     * @param task    job
     * @return whether the task ran here
     */
    public boolean runExclusively(String name, Duration holdFor, Runnable task) {
        if ( !tryLock(name, holdFor) ) {
            log.debug("Scheduled job {} skipped, another instance holds the lock", name);
            return false;
        }
        task.run();
        return true;
    }

    boolean tryLock(String name, Duration holdFor) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime until = now.plus(holdFor);
        // Atomic: only one replica's update matches an expired lock
        int updated = mapper.update(null, new UpdateWrapper<SchedulerLockRow>()
                .eq("name", name)
                .le("locked_until", now)
                .set("locked_until", until)
                .set("locked_by", instance));
        if ( updated == 1 ) {
            return true;
        }
        try {
            return mapper.insert(new SchedulerLockRow(name, until, instance)) == 1;
        } catch ( DataIntegrityViolationException e ) {
            // Another replica holds it (or just inserted it)
            return false;
        }
    }

    private static String instanceName() {
        String host;
        try {
            host = InetAddress.getLocalHost().getHostName();
        } catch ( Exception e ) {
            host = "unknown";
        }
        return host + "/" + ManagementFactory.getRuntimeMXBean().getPid();
    }
}
