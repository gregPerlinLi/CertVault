package com.gregperlinli.certvault.certificate;

import com.gregperlinli.certvault.config.properties.PkiProperties;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.List;

/**
 * Resolves {@link PkiProperties} into the extension options used when issuing certificates
 *
 * @author gregPerlinLi
 * @since 2026-12-16
 */
@Slf4j
@Component
public class PkiExtensions {

    /** Path of the public CA certificate download, see {@code PkiController} */
    public static final String CA_CERT_PATH = "/pki/ca/{uuid}.crt";

    private final PkiProperties properties;
    private CertExtensions.Options options = CertExtensions.Options.NONE;

    public PkiExtensions(PkiProperties properties) {
        this.properties = properties;
    }

    @PostConstruct
    void init() {
        String base = properties.getBaseUrl();
        String caIssuers = null;
        if ( !blank(base) ) {
            base = base.trim().replaceAll("/+$", "");
            URI uri = URI.create(base);
            if ( uri.getScheme() == null || uri.getHost() == null ) {
                throw new IllegalStateException("pki.base-url / SERVER_BASE_URL must be an absolute URL: " + base);
            }
            caIssuers = base + CA_CERT_PATH;
        }
        List<String> oids = properties.getPolicyOids() == null ? List.of()
                : properties.getPolicyOids().stream().map(String::trim).filter(s -> !s.isEmpty()).toList();
        String cps = blank(properties.getCpsUrl()) ? null : properties.getCpsUrl().trim();
        options = new CertExtensions.Options(caIssuers, oids, cps);
        CertExtensions.validate(options);
        log.info("Certificate extensions: CA issuers {}, policies {}, CPS {}",
                caIssuers == null ? "disabled" : caIssuers, oids.isEmpty() ? "none" : oids, cps == null ? "none" : cps);
    }

    public CertExtensions.Options options() {
        return options;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
