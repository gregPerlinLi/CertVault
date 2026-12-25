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

    /** Path of the public CRL download, see {@code PkiController} */
    public static final String CRL_PATH = "/pki/crl/{uuid}.crl";

    private final PkiProperties properties;
    private volatile CertExtensions.Options options = CertExtensions.Options.NONE;

    public PkiExtensions(PkiProperties properties) {
        this.properties = properties;
    }

    /**
     * Read the configuration, at startup and after it was changed. When it is not valid the previous options stay.
     */
    @PostConstruct
    public void reload() {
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
        String crl = null;
        if ( !blank(properties.getCrlBaseUrl()) ) {
            String crlBase = absolute(properties.getCrlBaseUrl(), "pki.crl-base-url");
            if ( crlBase.startsWith("https:") ) {
                log.warn("pki.crl-base-url uses https; CRL Distribution Points should use plain http "
                        + "(CA/Browser Forum BR 7.1.2.11.2), and clients may fail to fetch the CRL over TLS");
            }
            crl = crlBase + CRL_PATH;
        }
        CertExtensions.Options read = new CertExtensions.Options(caIssuers, oids, cps, crl);
        CertExtensions.validate(read);
        options = read;
        log.info("Certificate extensions: CA issuers {}, policies {}, CPS {}, CRL DP {}",
                caIssuers == null ? "disabled" : caIssuers, oids.isEmpty() ? "none" : oids, cps == null ? "none" : cps,
                crl == null ? "disabled" : crl);
    }

    public CertExtensions.Options options() {
        return options;
    }

    private static String absolute(String url, String name) {
        String base = url.trim().replaceAll("/+$", "");
        URI uri = URI.create(base);
        if ( uri.getScheme() == null || uri.getHost() == null ) {
            throw new IllegalStateException(name + " must be an absolute URL: " + base);
        }
        return base;
    }

    public java.time.Duration crlValidity() {
        return properties.getCrlValidity();
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
