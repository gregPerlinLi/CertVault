package com.gregperlinli.certvault.certificate;

import com.gregperlinli.certvault.domain.entities.*;
import com.gregperlinli.certvault.domain.entities.CertificateDetails.*;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.dto.CertChainDTO;
import com.gregperlinli.certvault.domain.dto.CertificateDetailsDTO;
import com.gregperlinli.certvault.domain.dto.InspectResultDTO;
import com.gregperlinli.certvault.domain.dto.Pkcs12DTO;
import com.gregperlinli.certvault.domain.dto.PrivkeyDetailsDTO;
import com.gregperlinli.certvault.domain.exception.ParamValidateException;
import com.gregperlinli.certvault.utils.CertUtils;
import org.bouncycastle.asn1.*;
import org.bouncycastle.asn1.nist.NISTNamedCurves;
import org.bouncycastle.asn1.pkcs.PKCSObjectIdentifiers;
import org.bouncycastle.asn1.pkcs.RSAPublicKey;
import org.bouncycastle.asn1.sec.SECNamedCurves;
import org.bouncycastle.asn1.x500.AttributeTypeAndValue;
import org.bouncycastle.asn1.x500.RDN;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x500.style.BCStyle;
import org.bouncycastle.asn1.x509.*;
import org.bouncycastle.asn1.x9.ECNamedCurveTable;
import org.bouncycastle.asn1.x9.X9ECParameters;
import org.bouncycastle.asn1.pkcs.PrivateKeyInfo;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.crypto.params.*;
import org.bouncycastle.crypto.util.PrivateKeyFactory;
import org.bouncycastle.crypto.util.SubjectPublicKeyInfoFactory;
import org.bouncycastle.math.ec.FixedPointCombMultiplier;
import org.bouncycastle.util.BigIntegers;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.operator.DefaultAlgorithmNameFinder;
import org.bouncycastle.operator.jcajce.JcaContentVerifierProviderBuilder;
import org.bouncycastle.util.io.pem.PemObject;
import org.bouncycastle.util.io.pem.PemReader;
import java.io.StringReader;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Security;
import java.security.Signature;
import java.security.cert.X509Certificate;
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
        return analyzeCertificate(CertUtils.parseCertificate(certBase64));
    }

    /**
     * 解析证书详细信息
     *
     * @param certHolder 已解析的证书
     * @return 证书详细信息对象
     * @throws Exception 解析异常
     */
    public static CertificateDetails analyzeCertificate(X509CertificateHolder certHolder) throws Exception {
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
     * @param privkeyBase64 Base64 编码的私钥（PEM 文本或 DER）
     * @return 私钥详细信息对象
     * @throws Exception 解析异常
     */
    public static PrivkeyDetails analyzePrivkey(String privkeyBase64) throws Exception {
        CertUtils.ParsedPrivateKey parsed = CertUtils.parsePrivateKeyInfo(privkeyBase64);
        PrivateKeyInfo info = parsed.info();
        AsymmetricKeyParameter key;
        try {
            key = PrivateKeyFactory.createKey(info);
        } catch (Exception e) {
            throw CertUtils.invalidKey("Unsupported or malformed private key.");
        }

        List<PrivkeyDetails.KeyParam> params = new ArrayList<>();
        AsymmetricKeyParameter publicKey;
        byte[] embeddedPublic = info.getPublicKeyData() == null ? null : info.getPublicKeyData().getOctets();
        Boolean consistent = null;
        String curveOid = null;
        Integer size = null;

        switch (key) {
            case RSAPrivateCrtKeyParameters rsa -> {
                params.add(param("privateExponent", rsa.getExponent()));
                params.add(param("prime1", rsa.getP()));
                params.add(param("prime2", rsa.getQ()));
                params.add(param("exponent1", rsa.getDP()));
                params.add(param("exponent2", rsa.getDQ()));
                params.add(param("coefficient", rsa.getQInv()));
                publicKey = new RSAKeyParameters(false, rsa.getModulus(), rsa.getPublicExponent());
                consistent = rsaConsistent(rsa);
            }
            case ECPrivateKeyParameters ec -> {
                ECDomainParameters domain = ec.getParameters();
                int fieldBytes = (domain.getCurve().getFieldSize() + 7) / 8;
                params.add(new PrivkeyDetails.KeyParam("privateValue",
                        HEX.formatHex(BigIntegers.asUnsignedByteArray(fieldBytes, ec.getD()))));
                ECPublicKeyParameters pub = new ECPublicKeyParameters(
                        new FixedPointCombMultiplier().multiply(domain.getG(), ec.getD()).normalize(), domain);
                publicKey = pub;
                if (embeddedPublic == null) {
                    org.bouncycastle.asn1.sec.ECPrivateKey sec1 =
                            org.bouncycastle.asn1.sec.ECPrivateKey.getInstance(info.parsePrivateKey());
                    if (sec1.getPublicKey() != null) {
                        embeddedPublic = sec1.getPublicKey().getOctets();
                    }
                }
                if (embeddedPublic != null) {
                    consistent = domain.getCurve().decodePoint(embeddedPublic).equals(pub.getQ());
                }
                if (info.getPrivateKeyAlgorithm().getParameters() instanceof ASN1ObjectIdentifier oid) {
                    curveOid = oid.getId();
                }
                size = domain.getCurve().getFieldSize();
            }
            case Ed25519PrivateKeyParameters ed -> {
                params.add(new PrivkeyDetails.KeyParam("seed", HEX.formatHex(ed.getEncoded())));
                publicKey = ed.generatePublicKey();
                consistent = embeddedConsistent(embeddedPublic, ed.generatePublicKey().getEncoded());
            }
            case Ed448PrivateKeyParameters ed -> {
                params.add(new PrivkeyDetails.KeyParam("seed", HEX.formatHex(ed.getEncoded())));
                publicKey = ed.generatePublicKey();
                consistent = embeddedConsistent(embeddedPublic, ed.generatePublicKey().getEncoded());
            }
            case X25519PrivateKeyParameters x -> {
                params.add(new PrivkeyDetails.KeyParam("privateValue", HEX.formatHex(x.getEncoded())));
                publicKey = x.generatePublicKey();
                consistent = embeddedConsistent(embeddedPublic, x.generatePublicKey().getEncoded());
            }
            case X448PrivateKeyParameters x -> {
                params.add(new PrivkeyDetails.KeyParam("privateValue", HEX.formatHex(x.getEncoded())));
                publicKey = x.generatePublicKey();
                consistent = embeddedConsistent(embeddedPublic, x.generatePublicKey().getEncoded());
            }
            default -> throw CertUtils.invalidKey("Unsupported private key algorithm.");
        }

        SubjectPublicKeyInfo spki = SubjectPublicKeyInfo.getInstance(
                SubjectPublicKeyInfoFactory.createSubjectPublicKeyInfo(publicKey).getEncoded());
        PublicKeyInfo pub = publicKeyInfo(spki);
        byte[] spkiDer = spki.getEncoded();
        byte[] spkiSha256 = MessageDigest.getInstance("SHA-256").digest(spkiDer);

        return new PrivkeyDetails()
                .setAlgorithm(pub.algorithm())
                .setOid(info.getPrivateKeyAlgorithm().getAlgorithm().getId())
                .setSize(pub.size() != null ? pub.size() : size)
                .setCurve(pub.curve())
                .setCurveOid(curveOid)
                .setFormat(parsed.format())
                .setPemType(parsed.pemType())
                .setPublicKeyEmbedded(embeddedPublic != null)
                .setConsistent(consistent)
                .setParams(params)
                .setPublicKey(pub)
                .setFingerprints(new PrivkeyDetails.KeyFingerprints(
                        HEX.formatHex(spkiSha256),
                        Base64.getEncoder().encodeToString(spkiSha256),
                        HEX.formatHex(MessageDigest.getInstance("SHA-1").digest(spki.getPublicKeyData().getBytes()))))
                .setEncoded(Base64.getEncoder().encodeToString(info.getEncoded()));
    }

    private static PrivkeyDetails.KeyParam param(String key, BigInteger value) {
        return new PrivkeyDetails.KeyParam(key, HEX.formatHex(unsigned(value)));
    }

    /**
     * RSA 私钥自洽性：n = p·q，且 e·d ≡ 1 (mod p-1) 与 (mod q-1)，以及 CRT 参数正确
     */
    private static boolean rsaConsistent(RSAPrivateCrtKeyParameters k) {
        BigInteger p = k.getP();
        BigInteger q = k.getQ();
        BigInteger e = k.getPublicExponent();
        BigInteger d = k.getExponent();
        if (p.signum() <= 0 || q.signum() <= 0) {
            return false;
        }
        BigInteger p1 = p.subtract(BigInteger.ONE);
        BigInteger q1 = q.subtract(BigInteger.ONE);
        try {
            return p.multiply(q).equals(k.getModulus())
                    && e.multiply(d).mod(p1).equals(BigInteger.ONE)
                    && e.multiply(d).mod(q1).equals(BigInteger.ONE)
                    && d.mod(p1).equals(k.getDP())
                    && d.mod(q1).equals(k.getDQ())
                    && q.modInverse(p).equals(k.getQInv());
        } catch (ArithmeticException ex) {
            return false;
        }
    }

    private static Boolean embeddedConsistent(byte[] embedded, byte[] derived) {
        return embedded == null ? null : Arrays.equals(embedded, derived);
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
        PrivateKey privateKey = CertUtils.parsePrivateKey(privkeyBase64);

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

    /**
     * 解析证书链：拆分 PEM 块，按签名关系找出每张证书的签发者，并按叶子到根排序
     *
     * @param chainBase64 Base64 编码的一个或多个 PEM 证书
     * @return 证书链分析结果
     * @throws Exception 解析异常
     */
    public static CertChainDTO analyzeChain(String chainBase64) throws Exception {
        return analyzeChain(chainBase64, PlatformCaLookup.NONE);
    }

    /**
     * 解析证书链，并在链不完整时依次从本平台的 CA 与系统信任库中查找签发者补全
     *
     * @param chainBase64 Base64 编码的一个或多个 PEM 证书
     * @param platform    本平台 CA 查询
     * @return 证书链分析结果
     * @throws Exception 解析异常
     */
    public static CertChainDTO analyzeChain(String chainBase64, PlatformCaLookup platform) throws Exception {
        String text;
        try {
            text = new String(Base64.getDecoder().decode(chainBase64), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            throw chainError("The input is not valid Base64.");
        }

        // 1. Split into certificates, skipping other PEM blocks and duplicates
        List<X509CertificateHolder> certs = new ArrayList<>();
        List<Integer> inputIndexes = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        int index = 0;
        int duplicates = 0;
        try (PemReader reader = new PemReader(new StringReader(text))) {
            PemObject obj;
            while ( (obj = reader.readPemObject()) != null ) {
                if ( !"CERTIFICATE".equals(obj.getType()) && !"X509 CERTIFICATE".equals(obj.getType()) ) {
                    continue;
                }
                X509CertificateHolder holder;
                try {
                    holder = new X509CertificateHolder(obj.getContent());
                } catch (Exception e) {
                    throw chainError("Certificate #" + (index + 1) + " is malformed.");
                }
                if ( seen.add(HEX.formatHex(MessageDigest.getInstance("SHA-256").digest(holder.getEncoded()))) ) {
                    certs.add(holder);
                    inputIndexes.add(index);
                } else {
                    duplicates++;
                }
                index++;
                if ( certs.size() > MAX_CHAIN_LENGTH ) {
                    throw chainError("A chain may contain at most " + MAX_CHAIN_LENGTH + " certificates.");
                }
            }
        } catch (java.io.IOException e) {
            throw chainError("Malformed PEM content.");
        }
        if ( certs.isEmpty() ) {
            throw chainError("No certificate found.");
        }

        // 2. Link every certificate to its issuer, preferring one whose key verifies the signature
        int n = certs.size();
        Integer[] parent = new Integer[n];
        Boolean[] signatureValid = new Boolean[n];
        boolean[] selfSigned = new boolean[n];
        for (int i = 0; i < n; i++) {
            X509CertificateHolder cert = certs.get(i);
            if ( cert.getSubject().equals(cert.getIssuer()) ) {
                selfSigned[i] = true;
                signatureValid[i] = verifySignature(cert, cert);
                continue;
            }
            Integer nameMatch = null;
            // Of several certificates of the same CA, one that is valid now
            List<Integer> order = new ArrayList<>(java.util.stream.IntStream.range(0, n).boxed().toList());
            order.sort(java.util.Comparator.comparing(j -> !certs.get(j).isValidOn(new Date())));
            for (int j : order) {
                if ( j == i || !certs.get(j).getSubject().equals(cert.getIssuer()) ) {
                    continue;
                }
                if ( verifySignature(cert, certs.get(j)) ) {
                    parent[i] = j;
                    signatureValid[i] = true;
                    break;
                }
                if ( nameMatch == null ) {
                    nameMatch = j;
                }
            }
            if ( parent[i] == null && nameMatch != null ) {
                parent[i] = nameMatch;
                signatureValid[i] = false;
            }
        }

        // 3. The leaf issues nothing; take the one with the longest path (input order breaks ties)
        boolean[] issuesOther = new boolean[n];
        for (int i = 0; i < n; i++) {
            if ( parent[i] != null ) {
                issuesOther[parent[i]] = true;
            }
        }
        List<Integer> path = null;
        for (int i = 0; i < n; i++) {
            if ( issuesOther[i] ) {
                continue;
            }
            List<Integer> candidate = walk(i, parent);
            if ( path == null || candidate.size() > path.size() ) {
                path = candidate;
            }
        }
        if ( path == null ) {
            // Every certificate issues another one (a loop); start from the first
            path = walk(0, parent);
        }

        // 4. Assemble
        List<CertChainDTO.ChainCert> chain = new ArrayList<>();
        for (int i : path) {
            chain.add(chainCert(certs.get(i), inputIndexes.get(i), selfSigned[i], signatureValid[i]));
        }

        // 5. Mark supplied certificates that are platform CAs
        for (int k = 0; k < chain.size(); k++) {
            PlatformCaLookup.Match m = platform.identify(certs.get(path.get(k)));
            if ( m != null ) {
                chain.get(k).setSource("PLATFORM_MATCH");
                chain.get(k).setPlatformCa(m.info());
            }
        }

        // 6. Complete the chain when its top is not a root: platform CAs first, then the system trust store
        X509CertificateHolder top = certs.get(path.getLast());
        for (int guard = 0; guard < 4 && chain.getLast().getSignatureValid() == null; guard++) {
            PlatformCaLookup.Match m = platform.findIssuer(top);
            X509CertificateHolder issuer = m != null ? m.cert() : TrustStore.findIssuer(top);
            if ( issuer == null ) {
                break;
            }
            chain.getLast().setSignatureValid(true);
            boolean issuerSelfSigned = issuer.getSubject().equals(issuer.getIssuer());
            CertChainDTO.ChainCert added = chainCert(issuer, null, issuerSelfSigned,
                    issuerSelfSigned ? verifySignature(issuer, issuer) : null);
            if ( m != null ) {
                added.setSource("PLATFORM");
                added.setPlatformCa(m.info());
            } else {
                added.setSource("TRUST_STORE");
            }
            chain.add(added);
            top = issuer;
        }

        // 7. Where the root comes from
        CertChainDTO.ChainCert last = chain.getLast();
        boolean rootPlatform = last.getSelfSigned() && last.getPlatformCa() != null;
        // A trust store entry is a trust anchor even when it is not self-signed
        boolean rootTrusted = "TRUST_STORE".equals(last.getSource());
        if ( last.getSelfSigned() && !rootTrusted && TrustStore.contains(top) ) {
            if ( "INPUT".equals(last.getSource()) ) {
                last.setSource("TRUST_STORE_MATCH");
            }
            rootTrusted = true;
        }
        Set<X509CertificateHolder> used = new HashSet<>();
        List<CertChainDTO> alternatives = alternatives(certs, inputIndexes, path.getFirst(), top, platform, used);
        List<CertChainDTO.ChainCert> unrelated = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            if ( !path.contains(i) && !used.contains(certs.get(i)) ) {
                unrelated.add(chainCert(certs.get(i), inputIndexes.get(i), selfSigned[i], signatureValid[i]));
            }
        }
        String status;
        if ( chain.stream().anyMatch(c -> Boolean.FALSE.equals(c.getSignatureValid())) ) {
            status = "BROKEN";
        } else if ( !chain.getLast().getSelfSigned() ) {
            status = "INCOMPLETE";
        } else {
            status = "COMPLETE";
        }
        return new CertChainDTO(status, rootTrusted, rootPlatform, duplicates, chain, unrelated, alternatives);
    }

    private static final int MAX_ALTERNATIVES = 5;
    private static final int MAX_ALTERNATIVE_DEPTH = 8;

    /**
     * One certificate on an alternative chain
     *
     * @param input position in the input, null when completed
     * @param match set for platform CAs
     */
    private record Link(X509CertificateHolder cert, Integer input, PlatformCaLookup.Match match) {
    }

    /**
     * Complete chains from the leaf to roots other than the one already found, one per root, shortest first
     *
     * @param used receives the certificates on these chains
     */
    private static List<CertChainDTO> alternatives(List<X509CertificateHolder> certs, List<Integer> inputIndexes, int leaf,
                                                   X509CertificateHolder foundTop, PlatformCaLookup platform,
                                                   Set<X509CertificateHolder> used) throws Exception {
        List<List<Link>> complete = new ArrayList<>();
        java.util.ArrayDeque<List<Link>> queue = new java.util.ArrayDeque<>();
        queue.add(List.of(new Link(certs.get(leaf), inputIndexes.get(leaf), platform.identify(certs.get(leaf)))));
        // A cross-signed CA as the first certificate: the chains start with its other certificates
        for (PlatformCaLookup.Match m : platform.siblings(certs.get(leaf))) {
            if ( m.cert().isValidOn(new Date()) ) {
                queue.add(List.of(new Link(m.cert(), null, m)));
            }
        }
        Set<Object> roots = new HashSet<>(Set.of(foundTop.getSubjectPublicKeyInfo()));
        for (int steps = 0; !queue.isEmpty() && steps < 200 && complete.size() < MAX_ALTERNATIVES; steps++) {
            List<Link> path = queue.poll();
            X509CertificateHolder last = path.getLast().cert();
            if ( last.getSubject().equals(last.getIssuer()) ) {
                if ( path.size() > 1 && verifySignature(last, last) && roots.add(last.getSubjectPublicKeyInfo()) ) {
                    complete.add(path);
                }
                continue;
            }
            if ( path.size() >= MAX_ALTERNATIVE_DEPTH ) {
                continue;
            }
            java.util.Map<X509CertificateHolder, Link> issuers = new java.util.LinkedHashMap<>();
            for (int i = 0; i < certs.size(); i++) {
                X509CertificateHolder c = certs.get(i);
                if ( c.getSubject().equals(last.getIssuer()) && verifySignature(last, c) ) {
                    issuers.put(c, new Link(c, inputIndexes.get(i), platform.identify(c)));
                }
            }
            platform.findIssuers(last).forEach(m -> issuers.putIfAbsent(m.cert(), new Link(m.cert(), null, m)));
            X509CertificateHolder stored = TrustStore.findIssuer(last);
            if ( stored != null ) {
                issuers.putIfAbsent(stored, new Link(stored, null, null));
            }
            for (Link l : issuers.values()) {
                // The same CA twice is a loop of mutual cross-signing
                boolean loop = path.stream().anyMatch(p -> p.cert().getSubjectPublicKeyInfo()
                        .equals(l.cert().getSubjectPublicKeyInfo()));
                if ( !loop && l.cert().isValidOn(new Date()) ) {
                    List<Link> next = new ArrayList<>(path);
                    next.add(l);
                    queue.add(next);
                }
            }
        }
        List<CertChainDTO> out = new ArrayList<>();
        for (List<Link> path : complete) {
            List<CertChainDTO.ChainCert> chain = new ArrayList<>();
            for (Link l : path) {
                boolean trusted = TrustStore.contains(l.cert());
                CertChainDTO.ChainCert c = chainCert(l.cert(), l.input(),
                        l.cert().getSubject().equals(l.cert().getIssuer()), true);
                if ( l.match() != null ) {
                    c.setPlatformCa(l.match().info());
                    c.setSource(l.input() == null ? "PLATFORM" : "PLATFORM_MATCH");
                } else if ( l.input() == null ) {
                    c.setSource("TRUST_STORE");
                } else if ( trusted ) {
                    c.setSource("TRUST_STORE_MATCH");
                }
                chain.add(c);
                used.add(l.cert());
            }
            out.add(new CertChainDTO("COMPLETE", TrustStore.contains(path.getLast().cert()),
                    path.getLast().match() != null, 0, chain, List.of()));
        }
        return out;
    }

    private static final int MAX_CHAIN_LENGTH = 20;

    /**
     * 自动识别输入内容（证书、证书链或私钥，PEM 或 DER）并返回对应的解析结果
     *
     * @param inputBase64 Base64 编码的 PEM 文本或 DER 字节
     * @return 解析结果
     * @throws Exception 解析异常
     */
    public static InspectResultDTO inspect(String inputBase64) throws Exception {
        return inspect(inputBase64, PlatformCaLookup.NONE);
    }

    /**
     * 自动识别输入内容，证书链会同时查询本平台的 CA
     *
     * @param inputBase64 Base64 编码的 PEM 文本或 DER 字节
     * @param platform    本平台 CA 查询
     * @return 解析结果
     * @throws Exception 解析异常
     */
    public static InspectResultDTO inspect(String inputBase64, PlatformCaLookup platform) throws Exception {
        return inspect(inputBase64, null, platform);
    }

    /**
     * 自动识别输入内容（证书、证书链、私钥或 PKCS#12 证书包）
     *
     * @param inputBase64 Base64 编码的 PEM 文本或 DER 字节
     * @param password    PKCS#12 证书包的密码，可为空
     * @param platform    本平台 CA 查询
     * @return 解析结果
     * @throws Exception 解析异常
     */
    public static InspectResultDTO inspect(String inputBase64, String password, PlatformCaLookup platform) throws Exception {
        byte[] raw;
        try {
            raw = Base64.getMimeDecoder().decode(inputBase64 == null ? "" : inputBase64.trim());
        } catch (IllegalArgumentException e) {
            throw chainError("The input is not valid Base64.");
        }
        if ( raw.length == 0 ) {
            throw chainError("The input cannot be empty.");
        }
        String text = new String(raw, StandardCharsets.UTF_8);
        if ( text.contains("-----BEGIN") ) {
            int certs = 0;
            boolean key = false;
            try (PemReader reader = new PemReader(new StringReader(text))) {
                PemObject obj;
                while ( (obj = reader.readPemObject()) != null ) {
                    String type = obj.getType();
                    if ( type.endsWith("PRIVATE KEY") ) {
                        key = true;
                    } else if ( type.endsWith("CERTIFICATE") ) {
                        certs++;
                    }
                }
            } catch (java.io.IOException e) {
                throw chainError("Invalid PEM format: check that every BEGIN line has a matching END line.");
            }
            if ( certs > 1 ) {
                return new InspectResultDTO("CHAIN", null, analyzeChain(inputBase64, platform), null);
            }
            if ( certs == 1 ) {
                return new InspectResultDTO("CERTIFICATE",
                        new CertificateDetailsDTO(analyzeCertificate(inputBase64)), null, null);
            }
            if ( key ) {
                return new InspectResultDTO("PRIVATE_KEY", null, null, new PrivkeyDetailsDTO(analyzePrivkey(inputBase64)));
            }
            throw chainError("Unsupported PEM content: expected a certificate, certificate chain or private key.");
        }
        // DER: PKCS#12 first, then a certificate, then a private key
        if ( Pkcs12Reader.looksLikePkcs12(raw) ) {
            return new InspectResultDTO("PKCS12", null, null, null, analyzePkcs12(raw, password, platform));
        }
        try {
            X509CertificateHolder holder = new X509CertificateHolder(raw);
            return new InspectResultDTO("CERTIFICATE", new CertificateDetailsDTO(analyzeCertificate(holder)), null, null);
        } catch (Exception ignored) {
            // not a certificate
        }
        try {
            return new InspectResultDTO("PRIVATE_KEY", null, null, new PrivkeyDetailsDTO(analyzePrivkey(inputBase64)));
        } catch (Exception ignored) {
            // not a private key either
        }
        throw chainError("Unrecognised format: expected a certificate, certificate chain, private key (PEM or DER) "
                + "or a PKCS#12 (PFX) file.");
    }

    /**
     * 解析 PKCS#12 证书包：证书按证书链分析，私钥逐个解析并与证书配对
     */
    private static Pkcs12DTO analyzePkcs12(byte[] der, String password, PlatformCaLookup platform) throws Exception {
        Pkcs12Reader.Result r = Pkcs12Reader.read(der, password);
        if ( r.passwordRequired() || r.wrongPassword() ) {
            return new Pkcs12DTO(r.passwordRequired(), r.wrongPassword(), r.macAlgorithm(), r.macIterations(),
                    List.of(), false, null, List.of(), List.of());
        }
        CertChainDTO chain = null;
        List<String> names = new ArrayList<>();
        List<String> spkis = new ArrayList<>();
        if ( !r.certificates().isEmpty() ) {
            StringBuilder pem = new StringBuilder();
            for (Pkcs12Reader.CertEntry c : r.certificates()) {
                pem.append("-----BEGIN CERTIFICATE-----\n")
                        .append(Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII))
                                .encodeToString(c.cert().getEncoded()))
                        .append("\n-----END CERTIFICATE-----\n");
                names.add(c.friendlyName());
                spkis.add(Base64.getEncoder().encodeToString(c.cert().getSubjectPublicKeyInfo().getEncoded()));
            }
            chain = analyzeChain(Base64.getEncoder().encodeToString(pem.toString().getBytes(StandardCharsets.US_ASCII)),
                    platform);
        }
        List<Pkcs12DTO.Key> keys = new ArrayList<>();
        for (Pkcs12Reader.KeyEntry k : r.keys()) {
            PrivkeyDetailsDTO details = new PrivkeyDetailsDTO(
                    analyzePrivkey(Base64.getEncoder().encodeToString(k.key().getEncoded())));
            Integer match = null;
            String spki = details.getPublicKey() == null ? null : details.getPublicKey().encoded();
            for (int i = 0; spki != null && i < spkis.size(); i++) {
                if ( spki.equals(spkis.get(i)) ) {
                    match = i;
                    break;
                }
            }
            if ( match == null && k.localKeyId() != null ) {
                // Fall back to the local key ID that ties a key to its certificate in the file
                for (int i = 0; i < r.certificates().size(); i++) {
                    if ( Arrays.equals(k.localKeyId(), r.certificates().get(i).localKeyId()) ) {
                        match = i;
                        break;
                    }
                }
            }
            keys.add(new Pkcs12DTO.Key(k.friendlyName(), match, details));
        }
        return new Pkcs12DTO(false, false, r.macAlgorithm(), r.macIterations(), r.encryption(), r.legacy(),
                chain, names, keys);
    }

    private static ParamValidateException chainError(String msg) {
        return new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), msg);
    }

    private static List<Integer> walk(int start, Integer[] parent) {
        List<Integer> path = new ArrayList<>();
        Integer cur = start;
        while ( cur != null && !path.contains(cur) ) {
            path.add(cur);
            cur = parent[cur];
        }
        return path;
    }

    public static boolean verifySignature(X509CertificateHolder cert, X509CertificateHolder issuer) {
        try {
            return cert.isSignatureValid(new JcaContentVerifierProviderBuilder().setProvider("BC").build(issuer));
        } catch (Exception e) {
            return false;
        }
    }

    private static CertChainDTO.ChainCert chainCert(X509CertificateHolder cert, Integer inputIndex,
                                                    boolean selfSigned, Boolean signatureValid) throws Exception {
        boolean ca = false;
        Extension bc = cert.getExtension(Extension.basicConstraints);
        if ( bc != null ) {
            ca = BasicConstraints.getInstance(bc.getParsedValue()).isCA();
        }
        return new CertChainDTO.ChainCert(inputIndex, "INPUT", ca, selfSigned, signatureValid,
                new CertificateDetailsDTO(analyzeCertificate(cert)));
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
        if ("1.3.101.110".equals(oid)) {
            return new PublicKeyInfo("X25519", oid, 255, null, null, HEX.formatHex(keyBytes), encoded);
        }
        if ("1.3.101.111".equals(oid)) {
            return new PublicKeyInfo("X448", oid, 448, null, null, HEX.formatHex(keyBytes), encoded);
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

}
