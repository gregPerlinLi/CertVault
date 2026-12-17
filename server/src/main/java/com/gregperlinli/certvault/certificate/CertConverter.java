package com.gregperlinli.certvault.certificate;

import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.entities.CertPrivkeyResult;
import com.gregperlinli.certvault.domain.exception.ParamValidateException;
import com.gregperlinli.certvault.utils.CertUtils;
import org.bouncycastle.asn1.ASN1Encodable;
import org.bouncycastle.asn1.DERBMPString;
import org.bouncycastle.asn1.DERNull;
import org.bouncycastle.asn1.DEROctetString;
import org.bouncycastle.asn1.nist.NISTObjectIdentifiers;
import org.bouncycastle.asn1.oiw.OIWObjectIdentifiers;
import org.bouncycastle.asn1.x500.RDN;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x500.style.BCStyle;
import org.bouncycastle.asn1.x500.style.IETFUtils;
import org.bouncycastle.cert.jcajce.JcaX509ExtensionUtils;
import org.bouncycastle.operator.OutputEncryptor;
import org.bouncycastle.pkcs.jcajce.JcePKCSPBEOutputEncryptorBuilder;
import org.bouncycastle.asn1.ASN1InputStream;
import org.bouncycastle.asn1.ASN1OctetString;
import org.bouncycastle.asn1.ASN1Sequence;
import org.bouncycastle.asn1.pkcs.*;
import org.bouncycastle.asn1.x509.AlgorithmIdentifier;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.openssl.jcajce.JcaPEMKeyConverter;
import org.bouncycastle.openssl.jcajce.JcaPEMWriter;
import org.bouncycastle.operator.InputDecryptor;
import org.bouncycastle.operator.InputDecryptorProvider;
import org.bouncycastle.pkcs.*;
import org.bouncycastle.pkcs.jcajce.JcaPKCS12SafeBagBuilder;
import org.bouncycastle.pkcs.jcajce.JcePKCS12MacCalculatorBuilder;
import org.bouncycastle.pkcs.jcajce.JcePKCSPBEInputDecryptorProviderBuilder;
import org.bouncycastle.util.io.pem.PemObject;
import org.bouncycastle.util.io.pem.PemWriter;

import java.io.ByteArrayInputStream;
import java.io.StringWriter;
import java.security.*;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Base64;

/**
 * Certificate Converter
 *
 * @author gregPerlinLi
 * @version 1.0.0
 * @className {@code CertificateConverter}
 * @date 2025/4/14 23:34
 */
public class CertConverter {

    static {
        Security.addProvider(new BouncyCastleProvider());
    }

    /** Key derivation iterations for PFX encryption and MAC, as the JDK uses */
    private static final int PFX_ITERATIONS = 10_000;

    /** Iterations of {@code openssl pkcs12 -export -legacy}, see {@link PfxMode#APPLE} */
    private static final int LEGACY_ITERATIONS = 2048;

    /**
     * How a PFX is protected
     */
    public enum PfxMode {
        /** PBES2 (AES-256-CBC, PBKDF2-HMAC-SHA256) and HMAC-SHA256, the JDK and OpenSSL 3 defaults */
        MODERN,
        /** PBE-SHA1-3DES for certificates and key, HMAC-SHA1: older Windows */
        COMPATIBLE,
        /**
         * Exactly what {@code openssl pkcs12 -export -legacy} writes: certificates with PBE-SHA1-RC2-40, the key
         * with PBE-SHA1-3DES, HMAC-SHA1, 2048 iterations. The macOS keychain rejects AES-protected files ("MAC
         * verification failed"), and this is the format it is known to import. RC2-40 only covers the public
         * certificates; the private key is 3DES.
         */
        APPLE
    }

    private static void addCertificate(PKCS12PfxPduBuilder builder, OutputEncryptor encryptor, PKCS12SafeBag bag)
            throws java.io.IOException {
        if ( encryptor != null ) {
            builder.addEncryptedData(encryptor, bag);
        } else {
            builder.addData(bag);
        }
    }

    /** Friendly name shown by key stores: the certificate's common name, or its whole subject */
    private static String friendlyName(X509Certificate certificate) {
        X500Name subject = X500Name.getInstance(certificate.getSubjectX500Principal().getEncoded());
        RDN[] cn = subject.getRDNs(BCStyle.CN);
        return cn.length > 0 ? IETFUtils.valueToString(cn[0].getFirst().getValue()) : subject.toString();
    }

    /**
     * 将 Base64 编码的 PEM 证书/私钥转换为 Base64 编码的 PKCS12 (PFX)
     *
     * @param encodedCertPem Base64 编码的完整 PEM 证书（包含头尾）
     * @param encodedKeyPem  Base64 编码的完整 PEM 私钥（包含头尾）
     * @param password       密码（可为空）
     * @return Base64 编码的 PFX 字节数组
     */
    public static String convertFromPemToPfx(String encodedCertPem, String encodedKeyPem, String password) throws Exception {
        return convertFromPemToPfx(encodedCertPem, encodedKeyPem, password, false);
    }

    /**
     * 将 Base64 编码的 PEM 证书/私钥转换为 Base64 编码的 PKCS12 (PFX)
     *
     * @param encodedCertPem Base64 编码的完整 PEM 证书（包含头尾）
     * @param encodedKeyPem  Base64 编码的完整 PEM 私钥（包含头尾）
     * @param password       密码（可为空）
     * @param compatible     兼容模式：使用 PBE-SHA1-3DES 加密与 HMAC-SHA1 校验，供不支持 AES 的旧系统导入
     * @return Base64 编码的 PFX 字节数组
     */
    public static String convertFromPemToPfx(String encodedCertPem, String encodedKeyPem, String password,
                                             boolean compatible) throws Exception {
        return convertFromPemToPfx(encodedCertPem, encodedKeyPem, password,
                compatible ? PfxMode.COMPATIBLE : PfxMode.MODERN);
    }

    /**
     * 将 Base64 编码的 PEM 证书/私钥转换为 Base64 编码的 PKCS12 (PFX)
     *
     * @param mode protection algorithms, see {@link PfxMode}
     * @return Base64 编码的 PFX 字节数组
     */
    public static String convertFromPemToPfx(String encodedCertPem, String encodedKeyPem, String password,
                                             PfxMode mode) throws Exception {
        boolean compatible = mode != PfxMode.MODERN;
        int iterations = mode == PfxMode.APPLE ? LEGACY_ITERATIONS : PFX_ITERATIONS;
        try {
            // 1. 参数基础校验
            if ( encodedCertPem == null || encodedCertPem.isEmpty() ) {
                throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), "At least a certificate must be provided.");
            }

            // 2. Modern protection, the same as the JDK's PKCS#12 keystore defaults:
            //    PBES2 (AES-256-CBC, PBKDF2-HMAC-SHA256) for certificates and keys, HMAC-SHA256 integrity
            //    Without a password encryption would protect nothing, so the content is left in clear
            //    (PBKDF2 refuses empty passwords) and only the MAC is kept
            boolean protect = password != null && !password.isEmpty();
            char[] pwd = protect ? password.toCharArray() : new char[0];
            //    Compatible mode: PBE-SHA1-3DES and HMAC-SHA1, which older Windows and macOS can import
            OutputEncryptor encryptor = !protect
                    ? null
                    : compatible
                    ? new JcePKCSPBEOutputEncryptorBuilder(PKCSObjectIdentifiers.pbeWithSHAAnd3_KeyTripleDES_CBC)
                            .setProvider("BC")
                            .setIterationCount(iterations)
                            .build(pwd)
                    : new JcePKCSPBEOutputEncryptorBuilder(NISTObjectIdentifiers.id_aes256_CBC)
                            .setProvider("BC")
                            .setPRF(new AlgorithmIdentifier(PKCSObjectIdentifiers.id_hmacWithSHA256, DERNull.INSTANCE))
                            .setIterationCount(iterations)
                            .build(pwd);
            //    Certificates are public: Apple mode encrypts them with RC2-40 like openssl -legacy
            OutputEncryptor certEncryptor = protect && mode == PfxMode.APPLE
                    ? new JcePKCSPBEOutputEncryptorBuilder(PKCSObjectIdentifiers.pbeWithSHAAnd40BitRC2_CBC)
                            .setProvider("BC")
                            .setIterationCount(iterations)
                            .build(pwd)
                    : encryptor;

            // 3. Certificate, tied to its key by the local key ID
            X509Certificate certificate = new JcaX509CertificateConverter()
                    .setProvider("BC")
                    .getCertificate(CertUtils.parseCertificate(encodedCertPem));
            DEROctetString localKeyId = new DEROctetString(new JcaX509ExtensionUtils()
                    .createSubjectKeyIdentifier(certificate.getPublicKey()).getKeyIdentifier());
            DERBMPString friendlyName = new DERBMPString(friendlyName(certificate));
            PKCS12SafeBagBuilder certBag = new JcaPKCS12SafeBagBuilder(certificate);
            certBag.addBagAttribute(PKCSObjectIdentifiers.pkcs_9_at_friendlyName, friendlyName);

            PKCS12PfxPduBuilder pfxBuilder = new PKCS12PfxPduBuilder();

            // 4. Private key (optional), always encrypted
            if ( encodedKeyPem != null && !encodedKeyPem.isEmpty() ) {
                PrivateKey privateKey = CertUtils.parsePrivateKey(encodedKeyPem);
                certBag.addBagAttribute(PKCSObjectIdentifiers.pkcs_9_at_localKeyId, localKeyId);
                PKCS12SafeBagBuilder keyBag = protect
                        ? new JcaPKCS12SafeBagBuilder(privateKey, encryptor)
                        : new JcaPKCS12SafeBagBuilder(privateKey);
                keyBag.addBagAttribute(PKCSObjectIdentifiers.pkcs_9_at_friendlyName, friendlyName);
                keyBag.addBagAttribute(PKCSObjectIdentifiers.pkcs_9_at_localKeyId, localKeyId);
                addCertificate(pfxBuilder, certEncryptor, certBag.build());
                pfxBuilder.addData(keyBag.build());
            } else {
                addCertificate(pfxBuilder, certEncryptor, certBag.build());
            }

            // 5. Integrity
            PKCS12MacCalculatorBuilder macCalculatorBuilder = new JcePKCS12MacCalculatorBuilder(
                    compatible ? OIWObjectIdentifiers.idSHA1 : NISTObjectIdentifiers.id_sha256)
                    .setProvider("BC")
                    .setIterationCount(iterations);
            PKCS12PfxPdu pfx = pfxBuilder.build(macCalculatorBuilder, pwd);

            return Base64.getEncoder().encodeToString(pfx.getEncoded());
        } catch (ParamValidateException e) {
            throw e;
        } catch (Exception e) {
            throw new CertificateException("PFX conversion failed: " + e.getMessage(), e);
        }
    }

    /**
     * 将 Base64 编码的 PFX 转换为独立的 PEM 证书和私钥（Base64编码后返回）
     *
     * @param pfxBase64 Base64编码的PFX数据
     * @param password  PFX密码（可为空）
     * @return 包含PEM证书和私钥的Base64编码结果对象
     */
    public static CertPrivkeyResult convertFromPfxToPem(String pfxBase64, String password) throws Exception {
        ASN1InputStream asn1In = null;
        try {
            byte[] pfxBytes = Base64.getDecoder().decode(pfxBase64);
            asn1In = new ASN1InputStream(pfxBytes);

            // 1. 解析PFX结构
            Pfx pfx = Pfx.getInstance(asn1In.readObject());
            ContentInfo authSafe = pfx.getAuthSafe();

            // 2. 解析authSafe内容
            ASN1OctetString authSafeOctets = (ASN1OctetString) authSafe.getContent();
            ASN1InputStream authSafeStream = new ASN1InputStream(authSafeOctets.getOctets());
            ASN1Sequence authSafeSeq = ASN1Sequence.getInstance(authSafeStream.readObject());

            StringWriter certWriter = new StringWriter();
            StringWriter keyWriter = new StringWriter();

            // 3. 遍历认证安全单元
            for (ASN1Encodable contentObj : authSafeSeq) {
                ContentInfo contentInfo = ContentInfo.getInstance(contentObj);
                ASN1OctetString contentOctets = (ASN1OctetString) contentInfo.getContent();

                // 4. 解析安全内容
                ASN1InputStream contentStream = new ASN1InputStream(contentOctets.getOctets());
                ASN1Sequence safeContents = ASN1Sequence.getInstance(contentStream.readObject());

                // 5. 处理安全内容
                for (ASN1Encodable safeBagObj : safeContents) {
                    SafeBag safeBag = SafeBag.getInstance(safeBagObj);

                    // 6. 处理证书
                    if (safeBag.getBagId().equals(PKCSObjectIdentifiers.certBag)) {
                        CertBag certBag = CertBag.getInstance(safeBag.getBagValue());
                        ASN1OctetString certValue = ASN1OctetString.getInstance(certBag.getCertValue());
                        X509CertificateHolder certHolder = new X509CertificateHolder(certValue.getOctets());
                        try (JcaPEMWriter pemWriter = new JcaPEMWriter(certWriter)) {
                            pemWriter.writeObject(new JcaX509CertificateConverter().getCertificate(certHolder));
                        }
                    }

                    // 7. 处理加密私钥
                    if (safeBag.getBagId().equals(PKCSObjectIdentifiers.keyBag)) {
                        // 未加密私钥
                        try {
                            PrivateKeyInfo keyInfo = PrivateKeyInfo.getInstance(safeBag.getBagValue());
                            try (JcaPEMWriter pemWriter = new JcaPEMWriter(keyWriter)) {
                                pemWriter.writeObject(new JcaPEMKeyConverter().getPrivateKey(keyInfo));
                            }
                        } catch (Exception e) {
                            throw new CertificateException("Failed to process unencrypted private key: " + e.getMessage());
                        }
                    } else if (safeBag.getBagId().equals(PKCSObjectIdentifiers.pkcs8ShroudedKeyBag)) {
                        // 加密私钥
                        try {
                            EncryptedPrivateKeyInfo encKeyInfo = EncryptedPrivateKeyInfo.getInstance(safeBag.getBagValue());
                            AlgorithmIdentifier algId = encKeyInfo.getEncryptionAlgorithm();
                            byte[] encryptedData = encKeyInfo.getEncryptedData();

                            InputDecryptorProvider decryptorProvider = new JcePKCSPBEInputDecryptorProviderBuilder()
                                    .setProvider("BC")
                                    .build((password != null) ? password.toCharArray() : new char[0]);

                            InputDecryptor decryptor = decryptorProvider.get(algId);
                            try (ASN1InputStream encIn = new ASN1InputStream(decryptor.getInputStream(new ByteArrayInputStream(encryptedData)))) {
                                PrivateKeyInfo keyInfo = PrivateKeyInfo.getInstance(encIn.readObject());
                                try (JcaPEMWriter pemWriter = new JcaPEMWriter(keyWriter)) {
                                    pemWriter.writeObject(new JcaPEMKeyConverter().getPrivateKey(keyInfo));
                                }
                            }
                        } catch (Exception e) {
                            throw new CertificateException("Failed to decrypt encrypted private key: " + e.getMessage());
                        }
                    }
                }
            }

            // 8. 生成结果
            return new CertPrivkeyResult(
                    Base64.getEncoder().encodeToString(certWriter.toString().getBytes()),
                    (!keyWriter.toString().isEmpty()) ?
                            Base64.getEncoder().encodeToString(keyWriter.toString().getBytes()) :
                            null
            );
        } finally {
            if (asn1In != null) {
                asn1In.close();
            }
        }
    }

    /**
     * 将 PEM 格式的证书和私钥转换为 DER 格式的证书和私钥
     * @param encodedCertPem PEM 格式的证书
     * @param encodedKeyPem PEM 格式的私钥
     * @return DER 格式的证书和私钥
     * @throws Exception 抛出异常
     */
    public static CertPrivkeyResult convertFromPemToDer(String encodedCertPem, String encodedKeyPem) throws Exception {
        // 1. 参数校验：证书 PEM 数据必须存在
        if (encodedCertPem == null || encodedCertPem.isEmpty()) {
            throw new ParamValidateException(
                    ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(),
                    "PEM Certificate data cannot be empty"
            );
        }

        // 2. 处理证书部分（必选）
        X509CertificateHolder certHolder = CertUtils.parseCertificate(encodedCertPem);
        byte[] certDerBytes = certHolder.getEncoded();
        String certBase64 = Base64.getEncoder().encodeToString(certDerBytes);

        // 3. 处理私钥部分（可选）
        String keyBase64 = null;
        if (encodedKeyPem != null && !encodedKeyPem.isEmpty()) {
            PrivateKey privateKey = CertUtils.parsePrivateKey(encodedKeyPem);
            PrivateKeyInfo keyInfo = PrivateKeyInfo.getInstance(privateKey.getEncoded());
            byte[] keyDerBytes = keyInfo.getEncoded();
            keyBase64 = Base64.getEncoder().encodeToString(keyDerBytes);
        }

        return new CertPrivkeyResult()
                .setCertBase64(certBase64)
                .setPrivateKeyBase64(keyBase64);

    }

    public static CertPrivkeyResult convertFromDerToPem(String encodedCertDer, String encodedKeyDer) throws Exception {
        // 1. 参数校验：证书 DER 数据必须存在
        if (encodedCertDer == null || encodedCertDer.isEmpty()) {
            throw new ParamValidateException(
                    ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(),
                    "DER Certificate data cannot be empty"
            );
        }

        // 2. 处理证书部分（必选）
        X509CertificateHolder certHolder = CertUtils.parseCertificate(encodedCertDer);
        String pemCert = CertUtils.generatePemCertificate(certHolder);
        String certBase64 = CertUtils.encodeBase64(pemCert.getBytes());

        // 3. 处理私钥部分（可选）
        String keyBase64 = null;
        if (encodedKeyDer != null && !encodedKeyDer.isEmpty()) {
            // Validate and normalise to PKCS#8 before re-encoding
            byte[] keyDerBytes = CertUtils.parsePrivateKeyInfo(encodedKeyDer).info().getEncoded();
            try (StringWriter keyWriter = new StringWriter()) {
                try (PemWriter pemWriter = new PemWriter(keyWriter)) {
                    pemWriter.writeObject(new PemObject("PRIVATE KEY", keyDerBytes));
                }
                keyBase64 = CertUtils.encodeBase64(keyWriter.toString().getBytes());
            }
        }

        return new CertPrivkeyResult()
                .setCertBase64(certBase64)
                .setPrivateKeyBase64(keyBase64);
    }

}
