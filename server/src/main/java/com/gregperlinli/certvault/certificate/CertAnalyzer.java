package com.gregperlinli.certvault.certificate;

import com.gregperlinli.certvault.domain.entities.*;
import com.gregperlinli.certvault.domain.entities.CertificateDetails.*;
import com.gregperlinli.certvault.utils.CertUtils;
import org.bouncycastle.asn1.*;
import org.bouncycastle.asn1.nist.NISTNamedCurves;
import org.bouncycastle.asn1.pkcs.PKCSObjectIdentifiers;
import org.bouncycastle.asn1.pkcs.PrivateKeyInfo;
import org.bouncycastle.asn1.pkcs.RSAPublicKey;
import org.bouncycastle.asn1.sec.SECNamedCurves;
import org.bouncycastle.asn1.x500.AttributeTypeAndValue;
import org.bouncycastle.asn1.x500.RDN;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x500.style.BCStyle;
import org.bouncycastle.asn1.x509.*;
import org.bouncycastle.asn1.x9.ECNamedCurveTable;
import org.bouncycastle.asn1.x9.X9ECParameters;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.jcajce.provider.asymmetric.util.EC5Util;
import org.bouncycastle.jcajce.provider.asymmetric.util.ECUtil;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.openssl.PEMKeyPair;
import org.bouncycastle.openssl.PEMParser;
import org.bouncycastle.openssl.jcajce.JcaPEMKeyConverter;
import org.bouncycastle.operator.DefaultAlgorithmNameFinder;

import java.io.StringReader;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Security;
import java.security.Signature;
import java.security.cert.X509Certificate;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.spec.*;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;

import static java.time.Instant.ofEpochMilli;

/**
 * Certificate Decoder
 *
 * @author gregPerlinLi
 * @version 2.0.0
 * @className {@code CertDecoder}
 * @date 2025/3/15 16:01
 */
public class CertAnalyzer {

    static {
        Security.addProvider(new BouncyCastleProvider());
    }

    private static final HexFormat HEX = HexFormat.of().withUpperCase();

    private static final Map<String, String> SIGNATURE_ALGORITHMS = Map.ofEntries(
            Map.entry("1.2.840.113549.1.1.4", "MD5 with RSA"),
            Map.entry("1.2.840.113549.1.1.5", "SHA-1 with RSA"),
            Map.entry("1.2.840.113549.1.1.10", "RSASSA-PSS"),
            Map.entry("1.2.840.113549.1.1.11", "SHA-256 with RSA"),
            Map.entry("1.2.840.113549.1.1.12", "SHA-384 with RSA"),
            Map.entry("1.2.840.113549.1.1.13", "SHA-512 with RSA"),
            Map.entry("1.2.840.113549.1.1.14", "SHA-224 with RSA"),
            Map.entry("1.2.840.10045.4.1", "ECDSA with SHA-1"),
            Map.entry("1.2.840.10045.4.3.1", "ECDSA with SHA-224"),
            Map.entry("1.2.840.10045.4.3.2", "ECDSA with SHA-256"),
            Map.entry("1.2.840.10045.4.3.3", "ECDSA with SHA-384"),
            Map.entry("1.2.840.10045.4.3.4", "ECDSA with SHA-512"),
            Map.entry("1.3.101.112", "Ed25519"),
            Map.entry("1.3.101.113", "Ed448"),
            Map.entry("1.2.156.10197.1.501", "SM2 with SM3")
    );

    private static final Map<String, String> EXTENSION_KEYS = Map.ofEntries(
            Map.entry(Extension.subjectAlternativeName.getId(), "subjectAltName"),
            Map.entry(Extension.issuerAlternativeName.getId(), "issuerAltName"),
            Map.entry(Extension.keyUsage.getId(), "keyUsage"),
            Map.entry(Extension.extendedKeyUsage.getId(), "extKeyUsage"),
            Map.entry(Extension.basicConstraints.getId(), "basicConstraints"),
            Map.entry(Extension.subjectKeyIdentifier.getId(), "subjectKeyId"),
            Map.entry(Extension.authorityKeyIdentifier.getId(), "authorityKeyId"),
            Map.entry(Extension.cRLDistributionPoints.getId(), "crlDistributionPoints"),
            Map.entry(Extension.authorityInfoAccess.getId(), "authorityInfoAccess"),
            Map.entry(Extension.certificatePolicies.getId(), "certificatePolicies"),
            Map.entry(Extension.nameConstraints.getId(), "nameConstraints"),
            Map.entry(Extension.policyConstraints.getId(), "policyConstraints"),
            Map.entry(Extension.inhibitAnyPolicy.getId(), "inhibitAnyPolicy"),
            Map.entry(Extension.freshestCRL.getId(), "freshestCrl"),
            Map.entry("1.3.6.1.4.1.11129.2.4.2", "sctList"),
            Map.entry("1.3.6.1.4.1.11129.2.4.3", "ctPoison"),
            Map.entry("1.3.6.1.5.5.7.1.24", "tlsFeature"),
            Map.entry("2.16.840.1.113730.1.1", "netscapeCertType"),
            Map.entry("2.16.840.1.113730.1.13", "netscapeComment")
    );

    private static final Map<String, String> EKU_KEYS = Map.ofEntries(
            Map.entry("1.3.6.1.5.5.7.3.1", "serverAuth"),
            Map.entry("1.3.6.1.5.5.7.3.2", "clientAuth"),
            Map.entry("1.3.6.1.5.5.7.3.3", "codeSigning"),
            Map.entry("1.3.6.1.5.5.7.3.4", "emailProtection"),
            Map.entry("1.3.6.1.5.5.7.3.5", "ipsecEndSystem"),
            Map.entry("1.3.6.1.5.5.7.3.6", "ipsecTunnel"),
            Map.entry("1.3.6.1.5.5.7.3.7", "ipsecUser"),
            Map.entry("1.3.6.1.5.5.7.3.8", "timeStamping"),
            Map.entry("1.3.6.1.5.5.7.3.9", "ocspSigning"),
            Map.entry("1.3.6.1.5.5.7.3.17", "ipsecIke"),
            Map.entry("2.5.29.37.0", "anyExtendedKeyUsage"),
            Map.entry("1.3.6.1.4.1.311.20.2.2", "smartcardLogon"),
            Map.entry("1.3.6.1.4.1.311.10.3.12", "documentSigning")
    );

    private static final Map<String, String> POLICY_KEYS = Map.ofEntries(
            Map.entry("2.5.29.32.0", "anyPolicy"),
            Map.entry("2.23.140.1.1", "ev"),
            Map.entry("2.23.140.1.2.1", "dv"),
            Map.entry("2.23.140.1.2.2", "ov"),
            Map.entry("2.23.140.1.2.3", "iv")
    );

    private static final String[] KEY_USAGES = {
            "digitalSignature", "nonRepudiation", "keyEncipherment", "dataEncipherment",
            "keyAgreement", "keyCertSign", "cRLSign", "encipherOnly", "decipherOnly"
    };

    private static final int[] KEY_USAGE_BITS = {
            KeyUsage.digitalSignature, KeyUsage.nonRepudiation, KeyUsage.keyEncipherment,
            KeyUsage.dataEncipherment, KeyUsage.keyAgreement, KeyUsage.keyCertSign,
            KeyUsage.cRLSign, KeyUsage.encipherOnly, KeyUsage.decipherOnly
    };

    /**
     * 解析证书详细信息
     *
     * @param certBase64 Base64编码的PEM证书
     * @return 证书详细信息对象
     * @throws Exception 解析异常
     */
    public static CertificateDetails analyzeCertificate(String certBase64) throws Exception {
        X509CertificateHolder certHolder = CertUtils.parseCertificate(certBase64);
        CertificateDetails details = new CertificateDetails();

        details.setVersion(certHolder.getVersionNumber());
        details.setSerialNumber(HEX.formatHex(certHolder.getSerialNumber().toByteArray()));
        details.setSubject(nameAttributes(certHolder.getSubject()));
        details.setIssuer(nameAttributes(certHolder.getIssuer()));
        details.setNotBefore(LocalDateTime.ofInstant(
                ofEpochMilli(certHolder.getNotBefore().getTime()),
                ZoneId.systemDefault()));
        details.setNotAfter(LocalDateTime.ofInstant(
                ofEpochMilli(certHolder.getNotAfter().getTime()),
                ZoneId.systemDefault()));
        details.setSignatureAlgorithm(signatureAlgorithm(certHolder.getSignatureAlgorithm()));
        details.setSignature(HEX.formatHex(certHolder.getSignature()));
        details.setPublicKey(publicKeyInfo(certHolder.getSubjectPublicKeyInfo()));

        byte[] der = certHolder.getEncoded();
        details.setFingerprints(new Fingerprints(
                HEX.formatHex(MessageDigest.getInstance("SHA-256").digest(der)),
                HEX.formatHex(MessageDigest.getInstance("SHA-1").digest(der))));

        List<ExtensionInfo> extensions = new ArrayList<>();
        Extensions exts = certHolder.getExtensions();
        if (exts != null) {
            for (ASN1ObjectIdentifier oid : exts.getExtensionOIDs()) {
                Extension ext = exts.getExtension(oid);
                extensions.add(new ExtensionInfo(
                        oid.getId(),
                        EXTENSION_KEYS.get(oid.getId()),
                        ext.isCritical(),
                        parseExtensionValues(oid.getId(), ext.getExtnValue().getOctets())));
            }
        }
        details.setExtensions(extensions);

        return details;
    }

    /**
     * 解析私钥详细信息
     *
     * @param privkeyBase64 Base64编码的PEM私钥
     * @return 私钥详细信息对象
     * @throws Exception 解析异常
     */
    public static PrivkeyDetails analyzePrivkey(String privkeyBase64) throws Exception {
        PrivateKey privateKey = CertUtils.parsePrivateKey(privkeyBase64);

        PrivkeyDetails privkeyDetails = new PrivkeyDetails();
        privkeyDetails.setAlgorithm(privateKey.getAlgorithm());
        privkeyDetails.setEncoded(CertUtils.encodeBase64(privateKey.getEncoded()));
        privkeyDetails.setFormat(privateKey.getFormat());

        if (privateKey instanceof RSAPrivateCrtKey rsaKey) {
            RSAPrivkeySpecific rsaPrivkeySpecific = new RSAPrivkeySpecific();
            parseRSAKey(rsaKey, rsaPrivkeySpecific);
            privkeyDetails.setPrivkeySpecific(rsaPrivkeySpecific);
        } else if (privateKey instanceof ECPrivateKey ecKey) {
            ECCPrivkeySpecific eccPrivkeySpecific = new ECCPrivkeySpecific();
            parseECKey(ecKey, eccPrivkeySpecific);
            ECParameterSpec params = ecKey.getParams();
            privkeyDetails.setParams(params);
            privkeyDetails.setPrivkeySpecific(eccPrivkeySpecific);
        } else if ("EdDSA".equals(privateKey.getAlgorithm())) {
            Ed25519PrivkeySpecific ed25519PrivkeySpecific = new Ed25519PrivkeySpecific();
            parseEd25519Key(privateKey, ed25519PrivkeySpecific);
            privkeyDetails.setPrivkeySpecific(ed25519PrivkeySpecific);
        } else {
            throw new IllegalArgumentException("Unsupported key type");
        }

        return privkeyDetails;

    }

    /**
     * 验证证书私钥是否正确
     *
     * @param privkeyBase64 Base64编码的PEM私钥
     * @param certBase64 Base64编码的PEM证书
     * @return 验证结果
     * @throws Exception 验证异常
     */
    public static Boolean certVerify(String privkeyBase64, String certBase64) throws Exception {
        // 1. 解析证书公钥
        X509Certificate certificate = new JcaX509CertificateConverter()
                .setProvider("BC")
                .getCertificate(CertUtils.parseCertificate(certBase64));
        PublicKey publicKey = certificate.getPublicKey();

        // 2. 解析私钥
        PrivateKey privateKey = parsePrivateKey(privkeyBase64);

        // 3. 签名验证
        return verifyKeyPair(publicKey, privateKey);
    }

    /**
     * 验证证书是否是CA证书
     *
     * @param certBase64 Base64编码的PEM证书
     * @return 是否是CA证书
     * @throws Exception 验证异常
     */
    public static Boolean verifyIsCa(String certBase64) throws Exception {
        if (certBase64 == null || certBase64.trim().isEmpty()) {
            throw new IllegalArgumentException("Certificate content cannot be empty");
        }

        X509CertificateHolder certHolder = CertUtils.parseCertificate(certBase64);
        Extensions extensions = certHolder.getExtensions();

        if (extensions != null) {
            Extension basicConstraintsExt = extensions.getExtension(Extension.basicConstraints);
            if (basicConstraintsExt != null) {
                BasicConstraints bc = BasicConstraints.getInstance(basicConstraintsExt.getParsedValue());
                return bc.isCA();
            }
        }

        return false;
    }

    private static List<NameAttribute> nameAttributes(X500Name name) {
        List<NameAttribute> attributes = new ArrayList<>();
        for (RDN rdn : name.getRDNs()) {
            for (AttributeTypeAndValue atv : rdn.getTypesAndValues()) {
                String oid = atv.getType().getId();
                String key = BCStyle.INSTANCE.oidToDisplayName(atv.getType());
                ASN1Encodable value = atv.getValue();
                String text = value instanceof ASN1String str ? str.getString() : value.toString();
                attributes.add(new NameAttribute(oid, key, text));
            }
        }
        return attributes;
    }

    private static CertificateDetails.Algorithm signatureAlgorithm(AlgorithmIdentifier id) {
        String oid = id.getAlgorithm().getId();
        String name = SIGNATURE_ALGORITHMS.get(oid);
        if (name == null) {
            String found = new DefaultAlgorithmNameFinder().getAlgorithmName(id);
            name = oid.equals(found) ? null : found;
        }
        return new CertificateDetails.Algorithm(oid, name);
    }

    private static PublicKeyInfo publicKeyInfo(SubjectPublicKeyInfo spki) throws Exception {
        AlgorithmIdentifier alg = spki.getAlgorithm();
        String oid = alg.getAlgorithm().getId();
        String encoded = Base64.getEncoder().encodeToString(spki.getEncoded());
        byte[] keyBytes = spki.getPublicKeyData().getBytes();

        if (PKCSObjectIdentifiers.rsaEncryption.getId().equals(oid)) {
            RSAPublicKey rsa = RSAPublicKey.getInstance(spki.parsePublicKey());
            BigInteger modulus = rsa.getModulus();
            return new PublicKeyInfo("RSA", oid, modulus.bitLength(), null,
                    rsa.getPublicExponent().toString(),
                    HEX.formatHex(unsigned(modulus)), encoded);
        }
        if ("1.2.840.10045.2.1".equals(oid)) {
            String curve = null;
            Integer size = null;
            ASN1Encodable params = alg.getParameters();
            if (params instanceof ASN1ObjectIdentifier curveOid) {
                curve = curveName(curveOid);
                X9ECParameters x9 = ECNamedCurveTable.getByOID(curveOid);
                if (x9 != null) {
                    size = x9.getCurve().getFieldSize();
                }
            }
            return new PublicKeyInfo("EC", oid, size, curve, null, HEX.formatHex(keyBytes), encoded);
        }
        if ("1.3.101.112".equals(oid)) {
            return new PublicKeyInfo("Ed25519", oid, 256, null, null, HEX.formatHex(keyBytes), encoded);
        }
        if ("1.3.101.113".equals(oid)) {
            return new PublicKeyInfo("Ed448", oid, 456, null, null, HEX.formatHex(keyBytes), encoded);
        }
        String found = new DefaultAlgorithmNameFinder().getAlgorithmName(alg);
        return new PublicKeyInfo(found, oid, null, null, null, HEX.formatHex(keyBytes), encoded);
    }

    private static String curveName(ASN1ObjectIdentifier oid) {
        String nist = NISTNamedCurves.getName(oid);
        String sec = SECNamedCurves.getName(oid);
        if (nist != null && sec != null) {
            return nist + " (" + sec + ")";
        }
        if (sec != null) {
            return sec;
        }
        String any = ECNamedCurveTable.getName(oid);
        return any != null ? any : oid.getId();
    }

    private static byte[] unsigned(BigInteger value) {
        byte[] bytes = value.toByteArray();
        if (bytes.length > 1 && bytes[0] == 0) {
            return Arrays.copyOfRange(bytes, 1, bytes.length);
        }
        return bytes;
    }

    private static ExtensionValue value(String kind, String value) {
        return new ExtensionValue(kind, value, null);
    }

    private static List<ExtensionValue> parseExtensionValues(String oid, byte[] bytes) {
        try {
            ASN1Primitive primitive = ASN1Primitive.fromByteArray(bytes);
            List<ExtensionValue> values = new ArrayList<>();
            switch (EXTENSION_KEYS.getOrDefault(oid, "")) {
                case "subjectAltName", "issuerAltName" -> {
                    for (GeneralName gn : GeneralNames.getInstance(primitive).getNames()) {
                        values.add(generalName(gn));
                    }
                }
                case "keyUsage" -> {
                    KeyUsage keyUsage = KeyUsage.getInstance(primitive);
                    for (int i = 0; i < KEY_USAGES.length; i++) {
                        if (keyUsage.hasUsages(KEY_USAGE_BITS[i])) {
                            values.add(value("keyUsage", KEY_USAGES[i]));
                        }
                    }
                }
                case "extKeyUsage" -> {
                    for (KeyPurposeId purpose : ExtendedKeyUsage.getInstance(primitive).getUsages()) {
                        String id = purpose.getId();
                        values.add(new ExtensionValue("eku", EKU_KEYS.get(id), id));
                    }
                }
                case "basicConstraints" -> {
                    BasicConstraints bc = BasicConstraints.getInstance(primitive);
                    values.add(value("ca", String.valueOf(bc.isCA())));
                    if (bc.isCA()) {
                        BigInteger pathLen = bc.getPathLenConstraint();
                        values.add(value("pathLen", pathLen == null ? null : pathLen.toString()));
                    }
                }
                case "subjectKeyId" -> values.add(value("keyId",
                        HEX.formatHex(ASN1OctetString.getInstance(primitive).getOctets())));
                case "authorityKeyId" -> {
                    AuthorityKeyIdentifier aki = AuthorityKeyIdentifier.getInstance(primitive);
                    if (aki.getKeyIdentifierOctets() != null) {
                        values.add(value("keyId", HEX.formatHex(aki.getKeyIdentifierOctets())));
                    }
                    if (aki.getAuthorityCertIssuer() != null) {
                        for (GeneralName gn : aki.getAuthorityCertIssuer().getNames()) {
                            values.add(generalName(gn));
                        }
                    }
                    if (aki.getAuthorityCertSerialNumber() != null) {
                        values.add(value("serial",
                                HEX.formatHex(aki.getAuthorityCertSerialNumber().toByteArray())));
                    }
                }
                case "crlDistributionPoints", "freshestCrl" -> {
                    for (DistributionPoint dp : CRLDistPoint.getInstance(primitive).getDistributionPoints()) {
                        DistributionPointName dpn = dp.getDistributionPoint();
                        if (dpn != null && dpn.getType() == DistributionPointName.FULL_NAME) {
                            for (GeneralName gn : GeneralNames.getInstance(dpn.getName()).getNames()) {
                                values.add(generalName(gn));
                            }
                        }
                    }
                }
                case "authorityInfoAccess" -> {
                    for (AccessDescription ad : AuthorityInformationAccess.getInstance(primitive).getAccessDescriptions()) {
                        String method = ad.getAccessMethod().getId();
                        String kind = AccessDescription.id_ad_ocsp.getId().equals(method) ? "ocsp"
                                : AccessDescription.id_ad_caIssuers.getId().equals(method) ? "caIssuers"
                                : "access";
                        values.add(new ExtensionValue(kind, generalNameText(ad.getAccessLocation()), method));
                    }
                }
                case "certificatePolicies" -> {
                    for (PolicyInformation pi : CertificatePolicies.getInstance(primitive).getPolicyInformation()) {
                        String id = pi.getPolicyIdentifier().getId();
                        values.add(new ExtensionValue("policy", POLICY_KEYS.get(id), id));
                        if (pi.getPolicyQualifiers() == null) {
                            continue;
                        }
                        for (ASN1Encodable q : pi.getPolicyQualifiers()) {
                            PolicyQualifierInfo pqi = PolicyQualifierInfo.getInstance(q);
                            if (PolicyQualifierId.id_qt_cps.equals(pqi.getPolicyQualifierId())) {
                                values.add(value("cps", ((ASN1String) pqi.getQualifier()).getString()));
                            } else if (PolicyQualifierId.id_qt_unotice.equals(pqi.getPolicyQualifierId())) {
                                UserNotice notice = UserNotice.getInstance(pqi.getQualifier());
                                if (notice.getExplicitText() != null) {
                                    values.add(value("notice", notice.getExplicitText().getString()));
                                }
                            }
                        }
                    }
                }
                case "nameConstraints" -> {
                    NameConstraints nc = NameConstraints.getInstance(primitive);
                    if (nc.getPermittedSubtrees() != null) {
                        for (GeneralSubtree st : nc.getPermittedSubtrees()) {
                            values.add(value("permitted", subtreeText(st.getBase())));
                        }
                    }
                    if (nc.getExcludedSubtrees() != null) {
                        for (GeneralSubtree st : nc.getExcludedSubtrees()) {
                            values.add(value("excluded", subtreeText(st.getBase())));
                        }
                    }
                }
                case "ctPoison" -> values.add(value("ctPoison", null));
                case "netscapeComment" -> values.add(value("text", ((ASN1String) primitive).getString()));
                default -> values.add(value("hex", HEX.formatHex(bytes)));
            }
            return values;
        } catch (Exception e) {
            return List.of(value("hex", HEX.formatHex(bytes)));
        }
    }

    private static ExtensionValue generalName(GeneralName gn) {
        String kind = switch (gn.getTagNo()) {
            case GeneralName.dNSName -> "dns";
            case GeneralName.iPAddress -> "ip";
            case GeneralName.rfc822Name -> "email";
            case GeneralName.uniformResourceIdentifier -> "uri";
            case GeneralName.directoryName -> "dirName";
            case GeneralName.registeredID -> "rid";
            default -> "otherName";
        };
        return value(kind, generalNameText(gn));
    }

    private static String generalNameText(GeneralName gn) {
        return switch (gn.getTagNo()) {
            case GeneralName.dNSName, GeneralName.rfc822Name, GeneralName.uniformResourceIdentifier ->
                    ((ASN1String) gn.getName()).getString();
            case GeneralName.iPAddress -> bytesToIpAddress(ASN1OctetString.getInstance(gn.getName()).getOctets());
            case GeneralName.directoryName -> X500Name.getInstance(gn.getName()).toString();
            case GeneralName.registeredID -> ASN1ObjectIdentifier.getInstance(gn.getName()).getId();
            default -> {
                try {
                    yield HEX.formatHex(gn.getName().toASN1Primitive().getEncoded());
                } catch (Exception e) {
                    yield gn.getName().toString();
                }
            }
        };
    }

    private static String subtreeText(GeneralName gn) {
        String label = switch (gn.getTagNo()) {
            case GeneralName.dNSName -> "DNS";
            case GeneralName.iPAddress -> "IP";
            case GeneralName.rfc822Name -> "Email";
            case GeneralName.uniformResourceIdentifier -> "URI";
            case GeneralName.directoryName -> "DirName";
            default -> "Other";
        };
        return label + ": " + generalNameText(gn);
    }

    private static String bytesToIpAddress(byte[] bytes) {
        if (bytes.length == 4) {
            return String.format("%d.%d.%d.%d", bytes[0] & 0xFF, bytes[1] & 0xFF, bytes[2] & 0xFF, bytes[3] & 0xFF);
        }
        if (bytes.length == 16) {
            return ipv6(bytes);
        }
        if (bytes.length == 8 || bytes.length == 32) {
            // Name constraints carry address followed by mask
            int half = bytes.length / 2;
            int prefix = 0;
            for (int i = half; i < bytes.length; i++) {
                prefix += Integer.bitCount(bytes[i] & 0xFF);
            }
            return bytesToIpAddress(Arrays.copyOf(bytes, half)) + "/" + prefix;
        }
        return HEX.formatHex(bytes);
    }

    private static String ipv6(byte[] bytes) {
        int[] groups = new int[8];
        for (int i = 0; i < 8; i++) {
            groups[i] = ((bytes[2 * i] & 0xFF) << 8) | (bytes[2 * i + 1] & 0xFF);
        }
        // Longest run of zero groups (length >= 2) collapses to "::"
        int bestStart = -1;
        int bestLen = 0;
        for (int i = 0; i < 8; ) {
            if (groups[i] != 0) {
                i++;
                continue;
            }
            int j = i;
            while (j < 8 && groups[j] == 0) {
                j++;
            }
            if (j - i > bestLen) {
                bestStart = i;
                bestLen = j - i;
            }
            i = j;
        }
        if (bestLen < 2) {
            bestStart = -1;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 8; i++) {
            if (i == bestStart) {
                sb.append("::");
                i += bestLen - 1;
                continue;
            }
            if (!sb.isEmpty() && sb.charAt(sb.length() - 1) != ':') {
                sb.append(':');
            }
            sb.append(Integer.toHexString(groups[i]));
        }
        return sb.toString();
    }

    private static PrivateKey parsePrivateKey(String privkeyBase64) throws Exception {
        byte[] pemBytes = Base64.getDecoder().decode(privkeyBase64);
        String pemContent = new String(pemBytes, StandardCharsets.UTF_8);

        try (PEMParser pemParser = new PEMParser(new StringReader(pemContent))) {
            Object obj = pemParser.readObject();

            if (obj instanceof PEMKeyPair keyPair) {
                // 处理 PEM 密钥对的情况
                return new JcaPEMKeyConverter().setProvider("BC").getPrivateKey(keyPair.getPrivateKeyInfo());
            } else if (obj instanceof PrivateKeyInfo pkcs8Key) {
                // 处理 PKCS#8 格式的私钥
                return new JcaPEMKeyConverter().setProvider("BC").getPrivateKey(pkcs8Key);
            } else {
                throw new IllegalArgumentException("Unsupported private key format");
            }
        }
    }

    private static boolean verifyKeyPair(PublicKey publicKey, PrivateKey privateKey) throws Exception {
        // 使用证书公钥和私钥进行签名验证
        String algorithm = publicKey.getAlgorithm();
        if ( "RSA".equals(algorithm) ) {
            algorithm = "SHA256with" + algorithm;
        } else if ( "EC".equals(algorithm)) {
            algorithm = "ECDSA";
        }
        Signature signature = Signature.getInstance(algorithm, "BC");

        byte[] data = "CertVaultVerification".getBytes(StandardCharsets.UTF_8);

        // 使用私钥签名
        signature.initSign(privateKey);
        signature.update(data);
        byte[] signed = signature.sign();

        // 使用公钥验证
        signature.initVerify(publicKey);
        signature.update(data);

        return signature.verify(signed);

    }

    /**
     * 解析RSA私钥
     *
     * @param key RSA私钥
     */
    private static void parseRSAKey(RSAPrivateCrtKey key, RSAPrivkeySpecific specific) {
        specific.setModulus(key.getModulus());
        RSAPrivkeySpecific.Prime prime = new RSAPrivkeySpecific.Prime();
        prime.setP(key.getPrimeP());
        prime.setQ(key.getPrimeQ());
        prime.setExponentP(key.getPrimeExponentP());
        prime.setExponentQ(key.getPrimeExponentQ());
        specific.setPrime(prime);
        specific.setPrivateExponent(key.getPrivateExponent());
        specific.setPublicExponent(key.getPublicExponent());
        specific.setCoefficient(key.getCrtCoefficient());
    }

    /**
     * 解析EC私钥
     *
     * @param key EC私钥
     */
    private static void parseECKey(ECPrivateKey key, ECCPrivkeySpecific specific) {
        ECParameterSpec params = key.getParams();
        ECPoint w = key.getParams().getGenerator();

        specific.setD(key.getS().toString());
        String curveName = "Unknown";
        try {
            // 将JCE参数转换为BC参数规格
            org.bouncycastle.jce.spec.ECParameterSpec bcSpec = EC5Util.convertSpec(params);

            // 通过参数规格查找OID
            ASN1ObjectIdentifier oid = ECUtil.getNamedCurveOid(bcSpec);

            if (oid != null) {
                // 通过 OID 获取人类可读名称
                String name = ECNamedCurveTable.getName(oid);
                curveName = name != null ?
                        oid.getId() + " (" + name + ")" :
                        oid.getId();
            } else {
                // 非标准曲线的备选显示方案
                curveName = "Custom Curve [" +
                        params.getCurve().getField().getFieldSize() + " bits]";
            }
            // 备选方案：通过参数规格查找OID
            // ASN1ObjectIdentifier oid = ECUtil.getNamedCurveOid(
            //         org.bouncycastle.jcajce.provider.asymmetric.util.EC5Util.convertSpec(params)
            // );
            // if (oid != null) {
            //     curveName = oid.getId() + " (" + ECUtil.getCurveName(oid) + ")";
            // }
        } catch (Exception e) {
            curveName = "Unrecognized Curve";
        }
        specific.setCurveName(curveName);
        ECCPrivkeySpecific.Q q = new ECCPrivkeySpecific.Q();
        q.setX(w.getAffineX());
        q.setY(w.getAffineY());
        q.setCoordinateSystem(params.getCurve().getField().getFieldSize());
        specific.setQ(q);
    }

    /**
     * 解析Ed25519私钥
     *
     * @param key Ed25519私钥
     */
    private static void parseEd25519Key(PrivateKey key, Ed25519PrivkeySpecific specific) {
        byte[] privateKeyBytes = key.getEncoded();

        // 1. 提取 X 坐标（前31字节）
        byte[] xBytes = Arrays.copyOf(privateKeyBytes, 31);
        // 前导零不影响数值
        BigInteger x = new BigInteger(1, xBytes);

        // 2. 解析 Y 的奇偶性（最后一位的最高位）
        boolean yOdd = (privateKeyBytes[31] & 0x80) != 0;

        // 3. 设置到 Point 对象
        Ed25519PrivkeySpecific.Point point = new Ed25519PrivkeySpecific.Point();
        point.setX(x);
        point.setYodd(yOdd);
        specific.setPoint(point);

        // 3. 设置私钥编码（DER格式）
        specific.setPointEncoding(Base64.getEncoder().encodeToString(key.getEncoded()));
    }

}
