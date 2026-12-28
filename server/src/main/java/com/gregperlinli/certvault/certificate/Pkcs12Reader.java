package com.gregperlinli.certvault.certificate;

import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.exception.ParamValidateException;
import org.bouncycastle.asn1.ASN1Encodable;
import org.bouncycastle.asn1.ASN1ObjectIdentifier;
import org.bouncycastle.asn1.ASN1OctetString;
import org.bouncycastle.asn1.ASN1String;
import org.bouncycastle.asn1.pkcs.*;
import org.bouncycastle.asn1.x509.AlgorithmIdentifier;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.operator.InputDecryptorProvider;
import org.bouncycastle.pkcs.*;
import org.bouncycastle.pkcs.jcajce.JcePKCS12MacCalculatorBuilderProvider;
import org.bouncycastle.pkcs.jcajce.JcePKCSPBEInputDecryptorProviderBuilder;

import java.util.*;

/**
 * Reads a PKCS#12 (PFX) file: certificates, private keys and how they are protected
 *
 * @author gregPerlinLi
 */
public final class Pkcs12Reader {

    /** PBKDF iterations above this are refused, they would tie up the server */
    private static final int MAX_ITERATIONS = 2_000_000;

    private static final Map<String, String> ALGORITHMS = Map.ofEntries(
            Map.entry("1.2.840.113549.1.12.1.1", "PBE-SHA1-RC4-128"),
            Map.entry("1.2.840.113549.1.12.1.2", "PBE-SHA1-RC4-40"),
            Map.entry("1.2.840.113549.1.12.1.3", "PBE-SHA1-3DES"),
            Map.entry("1.2.840.113549.1.12.1.4", "PBE-SHA1-2DES"),
            Map.entry("1.2.840.113549.1.12.1.5", "PBE-SHA1-RC2-128"),
            Map.entry("1.2.840.113549.1.12.1.6", "PBE-SHA1-RC2-40"),
            Map.entry("2.16.840.1.101.3.4.1.2", "AES-128-CBC"),
            Map.entry("2.16.840.1.101.3.4.1.22", "AES-192-CBC"),
            Map.entry("2.16.840.1.101.3.4.1.42", "AES-256-CBC"),
            Map.entry("1.2.840.113549.3.7", "3DES-CBC"),
            Map.entry("1.3.14.3.2.26", "SHA-1"),
            Map.entry("2.16.840.1.101.3.4.2.1", "SHA-256"),
            Map.entry("2.16.840.1.101.3.4.2.2", "SHA-384"),
            Map.entry("2.16.840.1.101.3.4.2.3", "SHA-512"),
            Map.entry("1.2.840.113549.2.9", "SHA-256"),
            Map.entry("1.2.840.113549.2.7", "SHA-1")
    );

    /** Old algorithms that modern tools should not produce any more */
    private static final Set<String> LEGACY = Set.of(
            "1.2.840.113549.1.12.1.1", "1.2.840.113549.1.12.1.2", "1.2.840.113549.1.12.1.3",
            "1.2.840.113549.1.12.1.4", "1.2.840.113549.1.12.1.5", "1.2.840.113549.1.12.1.6",
            "1.3.14.3.2.26");

    public record CertEntry(X509CertificateHolder cert, String friendlyName, byte[] localKeyId) {
    }

    public record KeyEntry(PrivateKeyInfo key, String friendlyName, byte[] localKeyId) {
    }

    /**
     * @param passwordRequired the file is protected and no password was given
     * @param wrongPassword    a password was given but does not open the file
     * @param encryption       algorithms protecting certificates and keys, in file order, without duplicates
     * @param legacy           any of the algorithms (or the MAC digest) is outdated
     */
    public record Result(boolean passwordRequired, boolean wrongPassword,
                         String macAlgorithm, Integer macIterations, List<String> encryption, boolean legacy,
                         List<CertEntry> certificates, List<KeyEntry> keys) {

        static Result locked(boolean wrong, String macAlgorithm, Integer macIterations) {
            return new Result(!wrong, wrong, macAlgorithm, macIterations, List.of(), false, List.of(), List.of());
        }
    }

    private Pkcs12Reader() {
    }

    /**
     * Whether the bytes look like a PKCS#12 PFX structure
     */
    public static boolean looksLikePkcs12(byte[] der) {
        try {
            Pfx pfx = Pfx.getInstance(der);
            return pfx.getAuthSafe() != null;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Opens the file with the password. An empty or {@code null} password also tries the empty password.
     */
    public static Result read(byte[] der, String password) {
        PKCS12PfxPdu pfx;
        try {
            pfx = new PKCS12PfxPdu(der);
        } catch (Exception e) {
            throw invalid("Invalid PKCS#12 (PFX) file: the content is malformed.");
        }

        String macAlgorithm = null;
        Integer macIterations = null;
        MacData mac = pfx.toASN1Structure().getMacData();
        if ( mac != null ) {
            ASN1ObjectIdentifier oid = mac.getMac().getAlgorithmId().getAlgorithm();
            macAlgorithm = ALGORITHMS.getOrDefault(oid.getId(), oid.getId());
            macIterations = mac.getIterationCount().intValue();
            checkIterations(macIterations);
        }

        boolean given = password != null && !password.isEmpty();
        // An empty password is encoded differently by different tools; try both forms
        List<char[]> candidates = given ? List.of(password.toCharArray()) : List.of(new char[0], new char[]{'\0'});

        char[] pwd = null;
        if ( pfx.hasMac() ) {
            for (char[] c : candidates) {
                try {
                    if ( pfx.isMacValid(new JcePKCS12MacCalculatorBuilderProvider().setProvider("BC"), c) ) {
                        pwd = c;
                        break;
                    }
                } catch (PKCSException e) {
                    // try the next form
                }
            }
            if ( pwd == null ) {
                return Result.locked(given, macAlgorithm, macIterations);
            }
        } else {
            pwd = candidates.getFirst();
        }

        // Without a MAC the password is only checked by decrypting; retry the other empty form if needed
        List<char[]> tries = new ArrayList<>(List.of(pwd));
        if ( !pfx.hasMac() && !given ) {
            tries.add(candidates.get(1));
        }
        for (char[] c : tries) {
            try {
                return decode(pfx, c, macAlgorithm, macIterations);
            } catch (WrongPassword e) {
                // try the next form
            }
        }
        return Result.locked(given, macAlgorithm, macIterations);
    }

    private static final class WrongPassword extends Exception {
    }

    private static Result decode(PKCS12PfxPdu pfx, char[] pwd, String macAlgorithm, Integer macIterations)
            throws WrongPassword {
        InputDecryptorProvider decryptor;
        try {
            decryptor = new JcePKCSPBEInputDecryptorProviderBuilder().setProvider("BC").build(pwd);
        } catch (Exception e) {
            throw invalid("Unsupported PKCS#12 (PFX) protection.");
        }
        List<CertEntry> certs = new ArrayList<>();
        List<KeyEntry> keys = new ArrayList<>();
        Set<String> encryption = new LinkedHashSet<>();
        boolean legacy = macAlgorithm != null && "SHA-1".equals(macAlgorithm);
        try {
            for (ContentInfo info : pfx.getContentInfos()) {
                PKCS12SafeBagFactory factory;
                if ( info.getContentType().equals(PKCSObjectIdentifiers.encryptedData) ) {
                    AlgorithmIdentifier alg = EncryptedData.getInstance(info.getContent()).getEncryptionAlgorithm();
                    encryption.add(algorithmName(alg));
                    legacy |= isLegacy(alg);
                    factory = new PKCS12SafeBagFactory(info, decryptor);
                } else {
                    factory = new PKCS12SafeBagFactory(info);
                }
                for (PKCS12SafeBag bag : factory.getSafeBags()) {
                    String name = attribute(bag, PKCSObjectIdentifiers.pkcs_9_at_friendlyName);
                    byte[] keyId = localKeyId(bag);
                    Object value = bag.getBagValue();
                    if ( value instanceof X509CertificateHolder cert ) {
                        certs.add(new CertEntry(cert, name, keyId));
                    } else if ( value instanceof PKCS8EncryptedPrivateKeyInfo enc ) {
                        AlgorithmIdentifier alg = enc.getEncryptionAlgorithm();
                        encryption.add(algorithmName(alg));
                        legacy |= isLegacy(alg);
                        keys.add(new KeyEntry(enc.decryptPrivateKeyInfo(decryptor), name, keyId));
                    } else if ( value instanceof PrivateKeyInfo key ) {
                        keys.add(new KeyEntry(key, name, keyId));
                    }
                }
            }
        } catch (ParamValidateException e) {
            throw e;
        } catch (PKCSException e) {
            throw new WrongPassword();
        } catch (Exception e) {
            throw invalid("Invalid PKCS#12 (PFX) file: " + Objects.requireNonNullElse(e.getMessage(), "cannot read its content."));
        }
        if ( certs.isEmpty() && keys.isEmpty() ) {
            throw invalid("The PKCS#12 (PFX) file contains no certificate or private key.");
        }
        return new Result(false, false, macAlgorithm, macIterations, List.copyOf(encryption), legacy, certs, keys);
    }

    private static String algorithmName(AlgorithmIdentifier alg) {
        String oid = alg.getAlgorithm().getId();
        if ( PKCSObjectIdentifiers.id_PBES2.getId().equals(oid) ) {
            PBES2Parameters p = PBES2Parameters.getInstance(alg.getParameters());
            PBKDF2Params kdf = PBKDF2Params.getInstance(p.getKeyDerivationFunc().getParameters());
            if ( kdf.getIterationCount() != null ) {
                checkIterations(kdf.getIterationCount().intValue());
            }
            String cipher = p.getEncryptionScheme().getAlgorithm().getId();
            String prf = kdf.getPrf() == null ? "SHA-1" : ALGORITHMS.getOrDefault(kdf.getPrf().getAlgorithm().getId(), "?");
            return "PBES2 (" + ALGORITHMS.getOrDefault(cipher, cipher) + ", PBKDF2-" + prf + ")";
        }
        if ( alg.getParameters() != null ) {
            try {
                checkIterations(PKCS12PBEParams.getInstance(alg.getParameters()).getIterations().intValue());
            } catch (ParamValidateException e) {
                throw e;
            } catch (Exception ignored) {
                // not PKCS#12 PBE parameters
            }
        }
        return ALGORITHMS.getOrDefault(oid, oid);
    }

    private static boolean isLegacy(AlgorithmIdentifier alg) {
        String oid = alg.getAlgorithm().getId();
        if ( PKCSObjectIdentifiers.id_PBES2.getId().equals(oid) ) {
            String cipher = PBES2Parameters.getInstance(alg.getParameters()).getEncryptionScheme().getAlgorithm().getId();
            return !cipher.startsWith("2.16.840.1.101.3.4.1.");
        }
        return LEGACY.contains(oid);
    }

    private static void checkIterations(int n) {
        if ( n > MAX_ITERATIONS ) {
            throw invalid("The PKCS#12 (PFX) file uses " + n + " key derivation iterations, more than the "
                    + MAX_ITERATIONS + " allowed.");
        }
    }

    private static String attribute(PKCS12SafeBag bag, ASN1ObjectIdentifier type) {
        for (Attribute a : bag.getAttributes() == null ? new Attribute[0] : bag.getAttributes()) {
            if ( a.getAttrType().equals(type) && a.getAttrValues().size() > 0
                    && a.getAttrValues().getObjectAt(0) instanceof ASN1String s ) {
                return s.getString();
            }
        }
        return null;
    }

    private static byte[] localKeyId(PKCS12SafeBag bag) {
        for (Attribute a : bag.getAttributes() == null ? new Attribute[0] : bag.getAttributes()) {
            if ( a.getAttrType().equals(PKCSObjectIdentifiers.pkcs_9_at_localKeyId) && a.getAttrValues().size() > 0 ) {
                ASN1Encodable v = a.getAttrValues().getObjectAt(0);
                if ( v instanceof ASN1OctetString o ) {
                    return o.getOctets();
                }
            }
        }
        return null;
    }

    private static ParamValidateException invalid(String msg) {
        return new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), msg);
    }
}
