package com.gregperlinli.certvault.certificate;

import lombok.extern.slf4j.Slf4j;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateHolder;

import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.util.*;

/**
 * CA certificates trusted by the JVM (the {@code cacerts} store, or the one set with
 * {@code javax.net.ssl.trustStore}), indexed by subject
 *
 * @author gregPerlinLi
 */
@Slf4j
final class TrustStore {

    private static volatile Map<X500Name, List<X509CertificateHolder>> bySubject;

    private TrustStore() {
    }

    private static Map<X500Name, List<X509CertificateHolder>> index() {
        Map<X500Name, List<X509CertificateHolder>> map = bySubject;
        if ( map != null ) {
            return map;
        }
        synchronized (TrustStore.class) {
            if ( bySubject != null ) {
                return bySubject;
            }
            map = new HashMap<>();
            try {
                TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
                tmf.init((KeyStore) null);
                for (TrustManager tm : tmf.getTrustManagers()) {
                    if ( tm instanceof X509TrustManager x509 ) {
                        for (X509Certificate c : x509.getAcceptedIssuers()) {
                            try {
                                X509CertificateHolder h = new JcaX509CertificateHolder(c);
                                map.computeIfAbsent(h.getSubject(), k -> new ArrayList<>()).add(h);
                            } catch (Exception ignored) {
                                // skip unreadable entries
                            }
                        }
                    }
                }
                log.info("Loaded {} trusted CA subjects from the system trust store", map.size());
            } catch (Exception e) {
                log.warn("Cannot load the system trust store: {}", e.getMessage());
            }
            bySubject = Collections.unmodifiableMap(map);
            return bySubject;
        }
    }

    /**
     * A trusted CA whose key verifies the certificate's signature
     */
    static X509CertificateHolder findIssuer(X509CertificateHolder cert) {
        for (X509CertificateHolder candidate : index().getOrDefault(cert.getIssuer(), List.of())) {
            if ( CertAnalyzer.verifySignature(cert, candidate) ) {
                return candidate;
            }
        }
        return null;
    }

    /**
     * Whether the exact certificate is in the trust store
     */
    static boolean contains(X509CertificateHolder cert) {
        return index().getOrDefault(cert.getSubject(), List.of()).stream().anyMatch(cert::equals);
    }
}
