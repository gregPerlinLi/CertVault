package com.gregperlinli.certvault.certificate;

import org.bouncycastle.asn1.x500.RDN;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x500.style.BCStyle;
import org.bouncycastle.asn1.x500.style.IETFUtils;
import org.bouncycastle.cert.X509CertificateHolder;

import java.net.IDN;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Apple configuration profiles (.mobileconfig) that install certificates on iOS, iPadOS, macOS and visionOS.
 * <p>
 * Root CAs use the {@code com.apple.security.root} payload, other CA certificates {@code com.apple.security.pkcs1}
 * and identities (certificate plus private key) {@code com.apple.security.pkcs12}. Profiles are not signed: the
 * device has no trusted certificate to verify a signature with yet, so it shows "Not Verified" either way.
 * <p>
 * UUIDs are derived from the identifiers, so the same profile downloaded twice is identical and a reinstall
 * replaces the earlier one.
 *
 * @author gregPerlinLi
 * @since 2026-12-17
 * @see <a href="https://developer.apple.com/documentation/devicemanagement/toplevel">TopLevel</a>
 */
public final class MobileConfig {

    public static final String MEDIA_TYPE = "application/x-apple-aspen-config";

    /**
     * Apple's certificate stack does not support Ed25519: iOS installs such a certificate but shows only the
     * OID 1.3.101.112 and cannot use it for TLS, and macOS refuses to import it
     */
    public static boolean supported(X509CertificateHolder cert) {
        String oid = cert.getSubjectPublicKeyInfo().getAlgorithm().getAlgorithm().getId();
        String sig = cert.getSignatureAlgorithm().getAlgorithm().getId();
        return !ED25519.equals(oid) && !ED25519.equals(sig) && !ED448.equals(oid) && !ED448.equals(sig);
    }

    private static final String ED25519 = "1.3.101.112";
    private static final String ED448 = "1.3.101.113";

    /** Used when no identifier is configured and SERVER_BASE_URL gives no usable host name */
    public static final String FALLBACK_PREFIX = "com.certvault";

    private static final Pattern IP = Pattern.compile("^[0-9.]+$|:");

    private MobileConfig() {
    }

    /**
     * One certificate in the profile
     *
     * @param der      DER encoded certificate, or the PKCS#12 bytes for an identity
     * @param name     display name
     * @param identity whether {@code der} is a PKCS#12 identity
     * @param root     whether it is a self-signed root (trust anchor)
     */
    public record Payload(byte[] der, String name, boolean identity, boolean root) {

        public static Payload certificate(X509CertificateHolder cert) throws Exception {
            return new Payload(cert.getEncoded(), commonName(cert.getSubject()),
                    false, cert.getSubject().equals(cert.getIssuer()));
        }

        public static Payload identity(byte[] pkcs12, String name) {
            return new Payload(pkcs12, name, true, false);
        }

        String type() {
            return identity ? "com.apple.security.pkcs12" : root ? "com.apple.security.root" : "com.apple.security.pkcs1";
        }
    }

    /**
     * Build a profile
     *
     * @param identifier   reverse-DNS identifier of the profile; installing the same identifier replaces it
     * @param displayName  name shown in Settings
     * @param description  text shown on the profile details screen
     * @param organization issuer shown on the profile
     * @param payloads     certificates to install
     * @return the XML property list
     */
    public static byte[] build(String identifier, String displayName, String description, String organization,
                               List<Payload> payloads) {
        StringBuilder x = new StringBuilder(4096);
        x.append("""
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
                <plist version="1.0">
                <dict>
                \t<key>PayloadContent</key>
                \t<array>
                """);
        for (int i = 0; i < payloads.size(); i++) {
            Payload p = payloads.get(i);
            String id = identifier + (p.identity() ? ".identity" : ".cert" + i);
            x.append("\t\t<dict>\n");
            if ( !p.identity() ) {
                key(x, 3, "PayloadCertificateFileName", fileName(p.name()) + ".cer");
            } else {
                key(x, 3, "PayloadCertificateFileName", fileName(p.name()) + ".p12");
            }
            x.append("\t\t\t<key>PayloadContent</key>\n\t\t\t<data>\n");
            String b64 = Base64.getMimeEncoder(52, "\n".getBytes(StandardCharsets.US_ASCII)).encodeToString(p.der());
            for (String line : b64.split("\n")) {
                x.append("\t\t\t").append(line).append('\n');
            }
            x.append("\t\t\t</data>\n");
            key(x, 3, "PayloadDescription", p.identity() ? "Adds a certificate and its private key"
                    : p.root() ? "Adds a root certificate" : "Adds an intermediate CA certificate");
            key(x, 3, "PayloadDisplayName", p.name());
            key(x, 3, "PayloadIdentifier", id);
            key(x, 3, "PayloadType", p.type());
            key(x, 3, "PayloadUUID", uuid(id));
            x.append("\t\t\t<key>PayloadVersion</key>\n\t\t\t<integer>1</integer>\n");
            x.append("\t\t</dict>\n");
        }
        x.append("\t</array>\n");
        key(x, 1, "PayloadDescription", description);
        key(x, 1, "PayloadDisplayName", displayName);
        key(x, 1, "PayloadIdentifier", identifier);
        key(x, 1, "PayloadOrganization", organization);
        key(x, 1, "PayloadRemovalDisallowed", null);
        key(x, 1, "PayloadType", "Configuration");
        key(x, 1, "PayloadUUID", uuid(identifier));
        x.append("\t<key>PayloadVersion</key>\n\t<integer>1</integer>\n");
        x.append("</dict>\n</plist>\n");
        return x.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static void key(StringBuilder x, int indent, String key, String value) {
        String tabs = "\t".repeat(indent);
        if ( value == null ) {
            // only PayloadRemovalDisallowed: false, so the user can always remove the profile
            x.append(tabs).append("<key>").append(key).append("</key>\n").append(tabs).append("<false/>\n");
            return;
        }
        x.append(tabs).append("<key>").append(key).append("</key>\n")
                .append(tabs).append("<string>").append(escape(value)).append("</string>\n");
    }

    static String escape(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&' -> b.append("&amp;");
                case '<' -> b.append("&lt;");
                case '>' -> b.append("&gt;");
                case '"' -> b.append("&quot;");
                default -> {
                    // XML 1.0 forbids most control characters
                    if ( c >= 0x20 || c == '\t' || c == '\n' || c == '\r' ) {
                        b.append(c);
                    }
                }
            }
        }
        return b.toString();
    }

    private static String uuid(String identifier) {
        return UUID.nameUUIDFromBytes(("certvault:" + identifier).getBytes(StandardCharsets.UTF_8))
                .toString().toUpperCase(Locale.ROOT);
    }

    /** A file name without path or shell-unfriendly characters */
    public static String fileName(String name) {
        String f = name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]+", "_").replaceAll("^[_.\\s]+|[_.\\s]+$", "");
        return f.isEmpty() ? "certificate" : f;
    }

    /** CN of a name, or the whole name when it has none */
    public static String commonName(X500Name name) {
        RDN[] cn = name.getRDNs(BCStyle.CN);
        return cn.length > 0 ? IETFUtils.valueToString(cn[0].getFirst().getValue()) : name.toString();
    }

    /**
     * The identifier prefix: the configured one, else the reversed host name of the base URL
     * ({@code https://cv.example.com} gives {@code com.example.cv}), else {@link #FALLBACK_PREFIX}
     */
    public static String prefix(String configured, String baseUrl) {
        String p = sanitize(configured);
        if ( !p.isEmpty() ) {
            return p;
        }
        String host = null;
        try {
            host = baseUrl == null || baseUrl.isBlank() ? null : URI.create(baseUrl.trim()).getHost();
        } catch ( IllegalArgumentException e ) {
            // fall back
        }
        if ( host == null || IP.matcher(host).find() || !host.contains(".") ) {
            return FALLBACK_PREFIX;
        }
        List<String> labels = new ArrayList<>(List.of(IDN.toASCII(host).toLowerCase(Locale.ROOT).split("\\.")));
        java.util.Collections.reverse(labels);
        p = sanitize(String.join(".", labels));
        return p.isEmpty() ? FALLBACK_PREFIX : p;
    }

    /** Lowercase reverse-DNS labels of letters, digits and hyphens */
    static String sanitize(String s) {
        if ( s == null ) {
            return "";
        }
        List<String> labels = new ArrayList<>();
        for (String label : s.trim().toLowerCase(Locale.ROOT).split("\\.")) {
            String l = label.replaceAll("[^a-z0-9-]", "-").replaceAll("^-+|-+$", "");
            if ( !l.isEmpty() ) {
                labels.add(l);
            }
        }
        return String.join(".", labels);
    }
}
