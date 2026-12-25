package com.gregperlinli.certvault.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gregperlinli.certvault.certificate.CertConverter;
import com.gregperlinli.certvault.certificate.MobileConfig;
import com.gregperlinli.certvault.config.properties.PkiProperties;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.entities.Ca;
import com.gregperlinli.certvault.domain.entities.Certificate;
import com.gregperlinli.certvault.domain.exception.ParamValidateException;
import com.gregperlinli.certvault.mapper.CaMapper;
import com.gregperlinli.certvault.mapper.CertificateMapper;
import com.gregperlinli.certvault.service.interfaces.ICertificateService;
import com.gregperlinli.certvault.utils.CertUtils;
import org.bouncycastle.asn1.x500.RDN;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x500.style.BCStyle;
import org.bouncycastle.asn1.x500.style.IETFUtils;
import org.bouncycastle.cert.X509CertificateHolder;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Apple configuration profiles for CA trust and SSL identities
 *
 * @author gregPerlinLi
 * @since 2026-12-17
 */
@Service
public class MobileConfigService {

    /** Guards against a parent loop in corrupted data */
    private static final int MAX_DEPTH = 16;

    private final CaMapper caMapper;
    private final CertificateMapper certificateMapper;
    private final ICertificateService certificateService;
    private final PkiProperties properties;

    public MobileConfigService(CaMapper caMapper, CertificateMapper certificateMapper,
                               ICertificateService certificateService, PkiProperties properties) {
        this.caMapper = caMapper;
        this.certificateMapper = certificateMapper;
        this.certificateService = certificateService;
        this.properties = properties;
    }

    /** Identifier prefix: pki.profile-identifier, else the reversed host of SERVER_BASE_URL */
    public String prefix() {
        return MobileConfig.prefix(properties.getProfileIdentifier(), properties.getServerBaseUrl());
    }

    /**
     * Profile installing a CA and every CA above it on the platform, so the whole chain is trusted at once.
     * Public: only certificates are included.
     *
     * @return the profile, or {@code null} when the CA does not exist
     */
    public byte[] caProfile(String caUuid) throws Exception {
        List<X509CertificateHolder> chain = caChain(caUuid);
        if ( chain.isEmpty() ) {
            return null;
        }
        requireSupported(chain);
        X509CertificateHolder ca = chain.getFirst();
        List<MobileConfig.Payload> payloads = new ArrayList<>();
        // Root first: the order Settings lists them in
        for (X509CertificateHolder c : chain.reversed()) {
            payloads.add(MobileConfig.Payload.certificate(c));
        }
        String name = MobileConfig.commonName(ca.getSubject());
        return MobileConfig.build(prefix() + ".ca." + caUuid, name,
                "Installs the certificate authority \"" + name + "\"" + (chain.size() > 1 ? " and its issuers" : "")
                        + ". After installing, turn on full trust for the root certificate in Settings > General > "
                        + "About > Certificate Trust Settings.",
                organization(ca.getSubject()), payloads);
    }

    /**
     * Profile installing an SSL certificate with its private key (PKCS#12, encrypted with {@code p12Password};
     * iOS asks for it during installation, it is never written into the profile), optionally with its CA chain.
     * Checks the user's identity and ownership like a private key export.
     */
    public byte[] identityProfile(String uuid, com.gregperlinli.certvault.security.IdentityProof proof, String owner, String p12Password,
                                  boolean includeChain) throws Exception {
        if ( p12Password == null || p12Password.isEmpty() ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(),
                    "A password protecting the private key is required.");
        }
        // Verifies the identity and that the caller may read this key
        String key = certificateService.getCertificatePrivkey(uuid, proof, owner);
        Certificate certificate = certificateMapper.selectOne(new QueryWrapper<Certificate>()
                .select("uuid", "cert", "ca_uuid").eq("uuid", uuid).eq("deleted", false));
        X509CertificateHolder leaf = CertUtils.parseCertificate(certificate.getCert());
        List<X509CertificateHolder> chain = includeChain ? caChain(certificate.getCaUuid()) : List.of();
        List<X509CertificateHolder> all = new ArrayList<>(chain);
        all.add(leaf);
        requireSupported(all);
        // The macOS keychain only imports the legacy PKCS#12 format
        byte[] p12 = Base64.getDecoder().decode(CertConverter.convertFromPemToPfx(certificate.getCert(), key,
                p12Password, CertConverter.PfxMode.APPLE));
        String name = MobileConfig.commonName(leaf.getSubject());
        List<MobileConfig.Payload> payloads = new ArrayList<>();
        for (X509CertificateHolder c : chain.reversed()) {
            payloads.add(MobileConfig.Payload.certificate(c));
        }
        payloads.add(MobileConfig.Payload.identity(p12, name));
        return MobileConfig.build(prefix() + ".ssl." + uuid, name,
                "Installs the certificate \"" + name + "\" with its private key, for client authentication"
                        + (includeChain ? ", and the certificate authorities that issued it" : "")
                        + ". You will be asked for the password that protects the private key.",
                organization(leaf.getSubject()), payloads);
    }

    /** Thrown for chains Apple devices cannot use */
    public static class UnsupportedOnAppleException extends ParamValidateException {
        public UnsupportedOnAppleException() {
            super(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(),
                    "Apple devices do not support Ed25519 certificates. Use an RSA or EC certificate authority.");
        }
    }

    private static void requireSupported(List<X509CertificateHolder> certs) {
        for (X509CertificateHolder c : certs) {
            if ( !MobileConfig.supported(c) ) {
                throw new UnsupportedOnAppleException();
            }
        }
    }

    /** The CA first, then its issuers up to the root (or the topmost CA held on the platform) */
    private List<X509CertificateHolder> caChain(String caUuid) throws Exception {
        List<X509CertificateHolder> chain = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        String next = caUuid;
        while ( next != null && seen.add(next) && chain.size() < MAX_DEPTH ) {
            Ca ca = caMapper.selectOne(new QueryWrapper<Ca>().select("uuid", "cert", "parent_ca")
                    .eq("uuid", next).eq("deleted", false));
            if ( ca == null ) {
                break;
            }
            chain.add(CertUtils.parseCertificate(ca.getCert()));
            next = ca.getParentCa();
        }
        return chain;
    }

    private static String organization(X500Name name) {
        RDN[] o = name.getRDNs(BCStyle.O);
        return o.length > 0 ? IETFUtils.valueToString(o[0].getFirst().getValue()) : "CertVault";
    }
}
