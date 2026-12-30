package com.gregperlinli.certvault.message;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gregperlinli.certvault.domain.entities.ApiToken;
import com.gregperlinli.certvault.domain.entities.Ca;
import com.gregperlinli.certvault.domain.entities.Certificate;
import com.gregperlinli.certvault.mapper.ApiTokenMapper;
import com.gregperlinli.certvault.mapper.CaMapper;
import com.gregperlinli.certvault.mapper.CertificateMapper;
import com.gregperlinli.certvault.service.RevocationService;
import com.gregperlinli.certvault.utils.SchedulerLock;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Reminds owners of certificates, CAs and API tokens before they expire, once per step
 *
 * @author gregPerlinLi
 * @since 2026-12-30
 */
@Component
@Slf4j
public class ExpiryReminder {

    /** Days before; 0 is after the expiry */
    static final List<Integer> CERT_STEPS = List.of(0, 1, 7, 30);
    static final List<Integer> TOKEN_STEPS = List.of(1, 7);

    /** What expired earlier is not mentioned any more, such as when this is first installed */
    private static final int LOOK_BACK_DAYS = 3;

    @Resource
    CertificateMapper certificateMapper;

    @Resource
    CaMapper caMapper;

    @Resource
    ApiTokenMapper apiTokenMapper;

    @Resource
    RevocationService revocationService;

    @Resource
    MessageStore store;

    @Resource
    SchedulerLock schedulerLock;

    @Scheduled(cron = "${message.reminder-cron:0 10 * * * *}")
    public void scheduled() {
        schedulerLock.runExclusively("expiry-reminder", Duration.ofMinutes(30), () -> {
            try {
                remind();
            } catch ( Exception e ) {
                log.error("Expiry reminders failed: {}", e.getMessage(), e);
            }
        });
    }

    public void remind() {
        LocalDateTime now = LocalDateTime.now();
        List<Certificate> certs = certificateMapper.selectList(new QueryWrapper<Certificate>()
                .select("uuid", "owner", "comment", "cert", "not_before", "not_after").eq("deleted", false)
                .between("not_after", now.minusDays(LOOK_BACK_DAYS), now.plusDays(30)));
        Set<String> revoked = revoked(RevocationService.SSL, certs, Certificate::getUuid, Certificate::getCert);
        certs.stream().filter(c -> !revoked.contains(c.getUuid())).forEach(c -> remind(MessageKind.SSL_EXPIRING,
                c.getOwner(), c.getUuid(), c.getComment(), c.getNotBefore(), c.getNotAfter(), CERT_STEPS, now));

        List<Ca> cas = caMapper.selectList(new QueryWrapper<Ca>()
                .select("uuid", "owner", "comment", "cert", "not_before", "not_after").eq("deleted", false)
                .between("not_after", now.minusDays(LOOK_BACK_DAYS), now.plusDays(30)));
        Set<String> revokedCas = revoked(RevocationService.CA, cas, Ca::getUuid, Ca::getCert);
        cas.stream().filter(c -> !revokedCas.contains(c.getUuid())).forEach(c -> remind(MessageKind.CA_EXPIRING,
                c.getOwner(), c.getUuid(), c.getComment(), c.getNotBefore(), c.getNotAfter(), CERT_STEPS, now));

        apiTokenMapper.selectList(new QueryWrapper<ApiToken>().eq("revoked", false)
                .between("expires_at", now, now.plusDays(7))).forEach(t -> remind(MessageKind.TOKEN_EXPIRING,
                t.getUid(), t.getUuid(), t.getName(), t.getRotatedAt() == null ? t.getCreatedAt() : t.getRotatedAt(),
                t.getExpiresAt(), TOKEN_STEPS, now));
    }

    private void remind(MessageKind kind, Integer owner, String uuid, String name, LocalDateTime from,
                        LocalDateTime until, List<Integer> steps, LocalDateTime now) {
        Integer step = step(from, until, steps, now);
        if ( step == null || owner == null ) {
            return;
        }
        String key = kind + ":" + uuid + ":" + until.atZone(ZoneId.systemDefault()).toEpochSecond() + ":" + step;
        store.postOnce(owner, kind, uuid, Map.of("name", name == null || name.isBlank() ? uuid : name, "step", step,
                "until", until.atZone(ZoneId.systemDefault()).toOffsetDateTime().toString()), key);
    }

    /**
     * The reminder due now, or null. Steps that take up more than half of the lifetime are left out: a certificate
     * for a week is not announced as expiring when it is issued.
     */
    static Integer step(LocalDateTime from, LocalDateTime until, List<Integer> steps, LocalDateTime now) {
        return steps.stream().filter(s -> !until.isAfter(now.plusDays(s))).findFirst()
                .filter(s -> from == null || !from.plusDays(2L * s).isAfter(until)).orElse(null);
    }

    private <T> Set<String> revoked(String type, List<T> rows, Function<T, String> uuid, Function<T, String> cert) {
        return revocationService.statuses(type, rows.stream().collect(Collectors.toMap(uuid, cert, (a, b) -> a))).keySet();
    }
}
