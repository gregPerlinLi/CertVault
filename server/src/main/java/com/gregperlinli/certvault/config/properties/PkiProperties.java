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
}
