package com.gregperlinli.certvault.utils;

import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.exception.ParamValidateException;
import org.bouncycastle.asn1.ASN1Encodable;
import org.bouncycastle.asn1.ASN1Integer;
import org.bouncycastle.asn1.ASN1OctetString;
import org.bouncycastle.asn1.ASN1Primitive;
import org.bouncycastle.asn1.ASN1Sequence;
import org.bouncycastle.asn1.DERNull;
import org.bouncycastle.asn1.pkcs.PKCSObjectIdentifiers;
import org.bouncycastle.asn1.pkcs.PrivateKeyInfo;
import org.bouncycastle.asn1.x509.AlgorithmIdentifier;
import org.bouncycastle.asn1.x9.X9ObjectIdentifiers;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.openssl.jcajce.JcaPEMKeyConverter;
import org.bouncycastle.util.io.pem.PemHeader;
import org.bouncycastle.util.io.pem.PemObject;
import org.bouncycastle.util.io.pem.PemReader;
import org.bouncycastle.util.io.pem.PemWriter;

import java.util.Base64;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.cert.CertificateException;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;

/**
 * Certificate Utils
 *
 * @author gregPerlinLi
 * @version 1.0.0
 * @className {@code CertUtils}
 * @date 2025/3/15 14:04
 */
public class CertUtils {

    /**
     * 辅助方法：生成 PEM 格式的证书字符串（包含头尾）
     *
     * @param certHolder 证书内容
     * @return PEM 格式的证书字符串（包含头尾）
     * @throws Exception 抛出异常
     */
    public static String generatePemCertificate(X509CertificateHolder certHolder) throws Exception {
        StringWriter writer = new StringWriter();
        try (PemWriter pemWriter = new PemWriter(writer)) {
            pemWriter.writeObject(new PemObject("CERTIFICATE", certHolder.getEncoded()));
        }
        return writer.toString();
    }

    /**
     * 辅助方法：生成 PEM 格式的私钥字符串（包含头尾）
     *
     * @param privateKey 私钥
     * @return PEM 格式的私钥字符串（包含头尾）
     * @throws Exception 抛出异常
     */
    public static String generatePemPrivateKey(PrivateKey privateKey) throws Exception {
        StringWriter writer = new StringWriter();
        try (PemWriter pemWriter = new PemWriter(writer)) {
            pemWriter.writeObject(new PemObject("PRIVATE KEY", PrivateKeyInfo.getInstance(privateKey.getEncoded()).getEncoded()));
        }
        return writer.toString();
    }

    /**
     * 辅助方法：Base64 编码
     *
     * @param data 需要编码的数据
     * @return Base64 编码后的字符串
     */
    public static String encodeBase64(byte[] data) {
        return java.util.Base64.getEncoder().encodeToString(data);
    }

    /**
     * 辅助方法：解析 Base64 编码的证书
     *
     * @param certBase64 Base64 编码的证书
     * @return X509CertificateHolder
     * @throws Exception 抛出异常
     */
    public static X509CertificateHolder parseCertificate(String certBase64) throws Exception {
        byte[] raw;
        try {
            raw = java.util.Base64.getMimeDecoder().decode(certBase64 == null ? "" : certBase64.trim());
        } catch (IllegalArgumentException e) {
            throw invalidCert("The certificate is not valid Base64.");
        }
        String text = new String(raw, StandardCharsets.UTF_8);
        if (!text.contains("-----BEGIN")) {
            // Raw DER
            try {
                return new X509CertificateHolder(raw);
            } catch (Exception e) {
                throw invalidCert("Invalid certificate format: expected a PEM or DER encoded X.509 certificate.");
            }
        }
        try (PemReader pemReader = new PemReader(new StringReader(text))) {
            PemObject pemObject;
            while ((pemObject = pemReader.readPemObject()) != null) {
                String type = pemObject.getType();
                if (type.endsWith("PRIVATE KEY")) {
                    throw invalidCert("This is a private key, not a certificate.");
                }
                if ("CERTIFICATE".equals(type) || "X509 CERTIFICATE".equals(type) || "TRUSTED CERTIFICATE".equals(type)) {
                    try {
                        return new X509CertificateHolder(pemObject.getContent());
                    } catch (Exception e) {
                        throw invalidCert("Invalid certificate format: the certificate content is malformed.");
                    }
                }
            }
        } catch (IOException e) {
            throw invalidCert("Invalid certificate format: the PEM content is malformed.");
        }
        throw invalidCert("No certificate found in the PEM content.");
    }

    /**
     * Parameter error for a certificate that cannot be read
     */
    public static ParamValidateException invalidCert(String msg) {
        return new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), msg);
    }

    /**
     * 辅助方法：解析 Base64 编码的私钥
     * <p>
     * 支持 PKCS#8（{@code PRIVATE KEY}）、PKCS#1（{@code RSA PRIVATE KEY}）、SEC1（{@code EC PRIVATE KEY}）
     * 的 PEM 或 DER 编码，以及标签与内容不匹配的情况（例如 PKCS#1 内容使用 {@code PRIVATE KEY} 标签）
     *
     * @param keyBase64 Base64 编码的私钥（PEM 文本或 DER）
     * @return PrivateKey
     * @throws ParamValidateException 私钥无法解析或已加密
     */
    public static PrivateKey parsePrivateKey(String keyBase64) {
        try {
            return new JcaPEMKeyConverter().getPrivateKey(parsePrivateKeyInfo(keyBase64).info());
        } catch (ParamValidateException e) {
            throw e;
        } catch (Exception e) {
            throw invalidKey("Unsupported or malformed private key.");
        }
    }

    /**
     * 解析后的私钥
     *
     * @param info    统一转换后的 PKCS#8 结构
     * @param format  输入的私钥结构：{@code PKCS#8}、{@code PKCS#1} 或 {@code SEC1}
     * @param pemType PEM 标签，DER 输入时为 {@code null}
     */
    public record ParsedPrivateKey(PrivateKeyInfo info, String format, String pemType) {
    }

    /**
     * 辅助方法：将 Base64 编码的私钥（PEM 文本或 DER）解析为 PKCS#8 结构，并记录原始格式
     *
     * @param keyBase64 Base64 编码的私钥
     * @return 解析结果
     * @throws ParamValidateException 私钥无法解析或已加密
     */
    public static ParsedPrivateKey parsePrivateKeyInfo(String keyBase64) {
        byte[] raw;
        try {
            raw = java.util.Base64.getMimeDecoder().decode(keyBase64 == null ? "" : keyBase64.trim());
        } catch (IllegalArgumentException e) {
            throw invalidKey("The private key is not valid Base64.");
        }
        String text = new String(raw, StandardCharsets.UTF_8);
        byte[] der = raw;
        String pemType = null;
        if (text.contains("-----BEGIN")) {
            der = null;
            try (PemReader pemReader = new PemReader(new StringReader(text))) {
                PemObject pemObject;
                while ((pemObject = pemReader.readPemObject()) != null) {
                    String type = pemObject.getType();
                    if (type.contains("ENCRYPTED") || pemObject.getHeaders().stream()
                            .anyMatch(h -> "Proc-Type".equalsIgnoreCase(((PemHeader) h).getName()))) {
                        throw invalidKey("Encrypted private keys are not supported, please decrypt it first.");
                    }
                    if (type.endsWith("PRIVATE KEY")) {
                        der = pemObject.getContent();
                        pemType = type;
                        break;
                    }
                }
            } catch (IOException e) {
                throw invalidKey("Invalid PEM private key content.");
            }
            if (der == null) {
                throw invalidKey("No private key found in the PEM content.");
            }
        }
        try {
            return toPrivateKeyInfo(der, pemType);
        } catch (ParamValidateException e) {
            throw e;
        } catch (Exception e) {
            throw invalidKey("Unsupported or malformed private key.");
        }
    }

    /**
     * 将 PKCS#8 / PKCS#1 / SEC1 的 DER 编码统一转换为 PKCS#8 {@link PrivateKeyInfo}
     */
    private static ParsedPrivateKey toPrivateKeyInfo(byte[] der, String pemType) throws IOException {
        ASN1Sequence seq = ASN1Sequence.getInstance(ASN1Primitive.fromByteArray(der));
        if (seq.size() >= 3 && seq.getObjectAt(1) instanceof ASN1Sequence) {
            // PKCS#8: SEQUENCE { version, AlgorithmIdentifier, OCTET STRING, ... }
            return new ParsedPrivateKey(PrivateKeyInfo.getInstance(seq), "PKCS#8", pemType);
        }
        if (seq.size() >= 9 && seq.getObjectAt(1) instanceof ASN1Integer) {
            // PKCS#1: RSAPrivateKey
            return new ParsedPrivateKey(new PrivateKeyInfo(
                    new AlgorithmIdentifier(PKCSObjectIdentifiers.rsaEncryption, DERNull.INSTANCE),
                    org.bouncycastle.asn1.pkcs.RSAPrivateKey.getInstance(seq)), "PKCS#1", pemType);
        }
        if (seq.size() >= 2 && seq.getObjectAt(1) instanceof ASN1OctetString) {
            // SEC1: ECPrivateKey
            org.bouncycastle.asn1.sec.ECPrivateKey ecKey = org.bouncycastle.asn1.sec.ECPrivateKey.getInstance(seq);
            ASN1Encodable params = ecKey.getParametersObject();
            if (params == null) {
                throw invalidKey("The EC private key does not specify its curve parameters.");
            }
            return new ParsedPrivateKey(new PrivateKeyInfo(
                    new AlgorithmIdentifier(X9ObjectIdentifiers.id_ecPublicKey, params), ecKey), "SEC1", pemType);
        }
        throw invalidKey("Unsupported private key format.");
    }

    public static ParamValidateException invalidKey(String msg) {
        return new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), msg);
    }

    /**
     * 辅助方法：获取证书的 BasicConstraints
     *
     * @param cert 证书
     * @return BasicConstraints
     */
    public static BasicConstraints getBasicConstraints(X509CertificateHolder cert) {
        Extension ext = cert.getExtensions().getExtension(Extension.basicConstraints);
        if (ext != null) {
            return BasicConstraints.getInstance(ext.getParsedValue());
        }
        return null;
    }

    /**
     * Certificates and keys as stored in the database: Base64 of PEM
     */
    public static String encodePem(String type, byte[] der) {
        String body = Base64.getMimeEncoder(64, new byte[]{'\n'}).encodeToString(der);
        return Base64.getEncoder().encodeToString(("-----BEGIN " + type + "-----\n" + body + "\n-----END " + type
                + "-----\n").getBytes(java.nio.charset.StandardCharsets.US_ASCII));
    }

    /**
     * How many CA certificates may follow a CA certificate in a path (RFC 5280 §4.2.1.9)
     *
     * @return null when there is no limit
     */
    public static Integer getPathLen(X509CertificateHolder cert) {
        Extension ext = cert.getExtension(Extension.basicConstraints);
        if ( ext == null ) {
            return null;
        }
        BasicConstraints bc = BasicConstraints.getInstance(ext.getParsedValue());
        return bc.getPathLenConstraint() == null ? null : bc.getPathLenConstraint().intValue();
    }

    /**
     * Whether a certificate is signed with its own key; equal names alone do not prove it
     */
    public static boolean isSelfSigned(X509CertificateHolder cert) {
        if ( !cert.getSubject().equals(cert.getIssuer()) ) {
            return false;
        }
        try {
            return cert.isSignatureValid(new org.bouncycastle.operator.jcajce.JcaContentVerifierProviderBuilder()
                    .setProvider(new org.bouncycastle.jce.provider.BouncyCastleProvider()).build(cert));
        } catch ( Exception e ) {
            return false;
        }
    }

    /**
     * 辅助方法：获取证书的密钥算法
     *
     * @param cert 证书
     * @return 密钥算法
     */
    public static String getCertificatePublicKeyAlgorithm(X509CertificateHolder cert) {
        try {
            PublicKey publicKey = new JcaX509CertificateConverter()
                    .setProvider("BC")
                    .getCertificate(cert)
                    .getPublicKey();
            return publicKey.getAlgorithm();
        } catch (CertificateException e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * 辅助方法：获取私钥的密钥算法
     *
     * @param privkey 私钥
     * @return 密钥算法
     */
    public static String getPrivateKeyAlgorithm(PrivateKey privkey) {
        try {
            return privkey.getAlgorithm();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * 辅助方法：获取证书的密钥长度
     *
     * @param cert 证书
     * @return 密钥长度
     */
    public static Integer getCertificatePublicKeySize(X509CertificateHolder cert) {
        try {
            PublicKey publicKey = new JcaX509CertificateConverter()
                    .setProvider("BC")
                    .getCertificate(cert)
                    .getPublicKey();
            Integer keySize = null;
            if (publicKey instanceof RSAPublicKey) {
                // RSA 密钥长度（模数位数）
                keySize = ((RSAPublicKey) publicKey).getModulus().bitLength();
            } else if (publicKey instanceof ECPublicKey) {
                // EC 密钥长度（椭圆曲线位数）
                keySize = ((ECPublicKey) publicKey).getParams().getCurve().getField().getFieldSize();
            } else if ("Ed25519".equals(publicKey.getAlgorithm())) {
                // Ed25519 固定密钥长度
                keySize = 256;
            } else {
                throw new UnsupportedOperationException("Unsupported key algorithm: " + publicKey.getAlgorithm());
            }
            return keySize;
        } catch (CertificateException e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * 辅助方法：获取私钥的密钥长度
     *
     * @param privkey 私钥
     * @return 密钥长度
     */
    public static Integer getPrivateKeySize(PrivateKey privkey) {
        try {
            Integer keySize = null;
            if (privkey instanceof RSAPrivateKey) {
                // RSA 密钥长度（模数位数）
                keySize = ((RSAPrivateKey) privkey).getModulus().bitLength();
            } else if (privkey instanceof ECPrivateKey) {
                // EC 密钥长度（椭圆曲线位数）
                keySize = ((ECPrivateKey) privkey).getParams().getCurve().getField().getFieldSize();
            } else if ("EdDSA".equals(privkey.getAlgorithm())) {
                // Ed25519 固定密钥长度
                keySize = 256;
            } else {
                throw new UnsupportedOperationException("Unsupported key algorithm: " + privkey.getAlgorithm());
            }
            return keySize;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

}
