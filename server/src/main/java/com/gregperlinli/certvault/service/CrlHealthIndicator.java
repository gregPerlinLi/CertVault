package com.gregperlinli.certvault.service;

import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Reports DOWN when a published CRL is about to expire: clients that check revocation may then reject every
 * certificate of that CA. Exposed under /actuator/health/crl on the management port.
 *
 * @author gregPerlinLi
 * @since 2026-12-17
 */
@Component("crl")
public class CrlHealthIndicator implements HealthIndicator {

    private static final Duration WARN_BEFORE = Duration.ofHours(24);

    private final RevocationService revocationService;

    public CrlHealthIndicator(RevocationService revocationService) {
        this.revocationService = revocationService;
    }

    @Override
    public Health health() {
        LocalDateTime earliest = revocationService.earliestNextUpdate();
        if ( earliest == null ) {
            return Health.up().withDetail("crls", 0).build();
        }
        Health.Builder builder = earliest.isAfter(LocalDateTime.now().plus(WARN_BEFORE)) ? Health.up() : Health.down();
        return builder.withDetail("earliestNextUpdate", earliest.toString()).build();
    }
}
