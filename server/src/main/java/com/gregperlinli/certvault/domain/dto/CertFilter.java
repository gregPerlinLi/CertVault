package com.gregperlinli.certvault.domain.dto;

/**
 * Filters for certificate lists
 *
 * @param status    validity: pending, active, expiring, expired or due (expires within 90 days or expired in the last 30)
 * @param algorithm key algorithm: RSA, EC or Ed25519
 * @param type      CA type: root or intermediate (CA lists only)
 * @param available CA availability (CA lists only)
 * @author gregPerlinLi
 * @since 2026-12-09
 */
public record CertFilter(String status, String algorithm, String type, Boolean available) {

    public static final CertFilter NONE = new CertFilter(null, null, null, null);

}
