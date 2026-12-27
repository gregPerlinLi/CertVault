package com.gregperlinli.certvault.config.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Name and logo of this installation in the web UI
 *
 * @author gregPerlinLi
 * @since 2026-12-27
 */
@ConfigurationProperties(prefix = "branding")
@Data
@Component
public class BrandingProperties {

    /**
     * Shown on the sign-in page, in the sidebar and in the browser tab
     */
    private String name = "CertVault";

    /**
     * An https address or an image as data URL. Empty: the CertVault logo.
     */
    private String logo = "";
}
