package com.gregperlinli.certvault.config.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Extensions written into issued certificates
 *
 * @author gregPerlinLi
 * @since 2026-12-16
 */
@ConfigurationProperties(prefix = "pki")
@Data
@Component
public class PkiProperties {

    /**
     * Public base URL for the CA issuer links (Authority Information Access). Falls back to
     * {@code SERVER_BASE_URL}; empty disables AIA.
     */
    private String baseUrl = "";

    /**
     * Policy OIDs for end-entity certificates. Defaults to the CA/Browser Forum OV policy.
     */
    private List<String> policyOids = List.of("2.23.140.1.2.2");

    /**
     * Certification Practice Statement URL added as a policy qualifier, empty for none
     */
    private String cpsUrl = "";

    /**
     * Base URL written into the CRL Distribution Points of issued certificates, e.g.
     * {@code http://pki.example.com}. It stays in every certificate until it expires, so use a stable address;
     * the CA/Browser Forum requires plain http. Empty: CRLs are still published at /pki/crl/{uuid}.crl but no
     * certificate points at them.
     */
    private String crlBaseUrl = "";

    /**
     * Validity of each CRL (thisUpdate to nextUpdate); it is re-signed when less than half remains
     */
    private java.time.Duration crlValidity = java.time.Duration.ofDays(7);

    /**
     * Reverse-DNS prefix of Apple configuration profile identifiers, e.g. {@code com.example.certvault}.
     * Empty: the reversed host name of {@code SERVER_BASE_URL}.
     */
    private String profileIdentifier = "";

    /**
     * {@code SERVER_BASE_URL}, the source of the default profile identifier
     */
    private String serverBaseUrl = "";
}
