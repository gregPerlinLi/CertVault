package com.gregperlinli.certvault.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.gregperlinli.certvault.certificate.CrlBuilder;
import com.gregperlinli.certvault.certificate.PkiExtensions;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.entities.*;
import com.gregperlinli.certvault.domain.exception.ParamValidateException;
import com.gregperlinli.certvault.mapper.*;
import com.gregperlinli.certvault.utils.CertUtils;
import com.gregperlinli.certvault.utils.EncryptAndDecryptUtils;
import com.gregperlinli.certvault.utils.SchedulerLock;
import lombok.extern.slf4j.Slf4j;
import org.bouncycastle.cert.X509CertificateHolder;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.math.BigInteger;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Serial numbers, revocations and CRLs.
 * <p>
 * Every certificate version gets a {@code cert_serial} row when it is issued, so it can still be revoked after a
 * renewal replaced the stored PEM. Each CA has one current CRL in the {@code crl} table, which every replica serves
 * as is. The CRL number advances with a conditional update, so concurrent replicas never sign two different CRLs
 * with the same number.
 *
 * @author gregPerlinLi
 * @since 2026-12-17
 */
@Slf4j
@Service
public class RevocationService {

    public static final String SSL = "SSL";
    public static final String CA = "CA";

    /** RFC 5280 §5.3.1 CRLReason codes offered to users; 6 (certificateHold) and 8 (removeFromCRL) are not */
    public static final int UNSPECIFIED = 0;
    public static final int KEY_COMPROMISE = 1;
    public static final int CA_COMPROMISE = 2;
    public static final int AFFILIATION_CHANGED = 3;
    public static final int SUPERSEDED = 4;
    public static final int CESSATION_OF_OPERATION = 5;
    public static final int PRIVILEGE_WITHDRAWN = 9;

    private static final Set<Integer> SSL_REASONS = Set.of(UNSPECIFIED, KEY_COMPROMISE, AFFILIATION_CHANGED,
            SUPERSEDED, CESSATION_OF_OPERATION, PRIVILEGE_WITHDRAWN);
    private static final Set<Integer> CA_REASONS = Set.of(UNSPECIFIED, KEY_COMPROMISE, CA_COMPROMISE,
            AFFILIATION_CHANGED, SUPERSEDED, CESSATION_OF_OPERATION, PRIVILEGE_WITHDRAWN);

    private final CertSerialMapper serialMapper;
    private final RevocationMapper revocationMapper;
    private final CrlMapper crlMapper;
    private final CaMapper caMapper;
    private final CertificateMapper certificateMapper;
    private final SchedulerLock schedulerLock;
    private final PkiExtensions pkiExtensions;

    public RevocationService(CertSerialMapper serialMapper, RevocationMapper revocationMapper, CrlMapper crlMapper,
                             CaMapper caMapper, CertificateMapper certificateMapper, SchedulerLock schedulerLock,
                             PkiExtensions pkiExtensions) {
        this.serialMapper = serialMapper;
        this.revocationMapper = revocationMapper;
        this.crlMapper = crlMapper;
        this.caMapper = caMapper;
        this.certificateMapper = certificateMapper;
        this.schedulerLock = schedulerLock;
        this.pkiExtensions = pkiExtensions;
    }

    // ------------------------------------------------------------------ serial numbers

    /**
     * Remember the serial number of a newly issued or renewed certificate
     *
     * @param certBase64 the certificate, as stored (Base64 of PEM)
     */
    public void recordSerial(String targetType, String targetUuid, String certBase64) {
        try {
            X509CertificateHolder cert = CertUtils.parseCertificate(certBase64);
            String issuer = issuerUuidOf(targetType, targetUuid);
            if ( issuer != null ) {
                insertSerial(issuer, cert, targetType, targetUuid);
            }
        } catch ( Exception e ) {
            // Never fail an issuance because of bookkeeping; the backfill picks it up on the next start
            log.error("Failed to record the serial number of {} {}: {}", targetType, targetUuid, e.getMessage());
        }
    }

    /**
     * Remember the serial number of a cross certificate, whose issuer is not the parent of the CA
     */
    public void recordCrossSerial(String issuerUuid, String caUuid, X509CertificateHolder cert) {
        insertSerial(issuerUuid, cert, CA, caUuid);
    }

    private void insertSerial(String issuerUuid, X509CertificateHolder cert, String targetType, String targetUuid) {
        CertSerial row = new CertSerial()
                .setIssuerUuid(issuerUuid)
                .setSerialHex(CrlBuilder.hex(cert.getSerialNumber()))
                .setTargetType(targetType)
                .setTargetUuid(targetUuid)
                .setNotAfter(local(cert.getNotAfter()))
                .setIssuedAt(LocalDateTime.now().truncatedTo(ChronoUnit.MILLIS));
        try {
            serialMapper.insert(row);
        } catch ( DuplicateKeyException e ) {
            // already recorded
        }
    }

    /**
     * The CA that issued a certificate: the CA itself for a self-signed root, null for an imported CA whose
     * issuer is not on this platform
     */
    private String issuerUuidOf(String targetType, String targetUuid) {
        if ( SSL.equals(targetType) ) {
            Certificate c = certificateMapper.selectOne(new QueryWrapper<Certificate>()
                    .select("ca_uuid").eq("uuid", targetUuid));
            return c == null ? null : c.getCaUuid();
        }
        Ca ca = caMapper.selectOne(new QueryWrapper<Ca>().select("uuid", "parent_ca", "cert").eq("uuid", targetUuid));
        return ca == null ? null : caIssuer(ca);
    }

    /**
     * Issuer of a CA certificate on this platform: its parent, itself when self-signed, or null for an imported
     * CA whose issuer is outside the platform (it cannot be revoked here)
     */
    private static String caIssuer(Ca ca) {
        if ( ca.getParentCa() != null ) {
            return ca.getParentCa();
        }
        try {
            X509CertificateHolder cert = CertUtils.parseCertificate(ca.getCert());
            return CertUtils.isSelfSigned(cert) ? ca.getUuid() : null;
        } catch ( Exception e ) {
            return null;
        }
    }

    /**
     * Record the serial numbers of certificates issued before this table existed. Versions replaced by renewal
     * before then cannot be recovered.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void backfillOnStartup() {
        schedulerLock.runExclusively("cert-serial-backfill", Duration.ofMinutes(10), this::backfill);
    }

    public int backfill() {
        Set<String> known = new HashSet<>();
        serialMapper.selectList(new QueryWrapper<CertSerial>().select("target_type", "target_uuid"))
                .forEach(s -> known.add(s.getTargetType() + "|" + s.getTargetUuid()));
        int added = 0;
        for (Ca ca : caMapper.selectList(new QueryWrapper<Ca>().select("uuid", "parent_ca", "cert"))) {
            if ( known.contains(CA + "|" + ca.getUuid()) ) {
                continue;
            }
            String issuer = caIssuer(ca);
            if ( issuer == null ) {
                continue;
            }
            try {
                insertSerial(issuer, CertUtils.parseCertificate(ca.getCert()), CA, ca.getUuid());
                added++;
            } catch ( Exception e ) {
                log.warn("Cannot backfill the serial of CA {}: {}", ca.getUuid(), e.getMessage());
            }
        }
        for (Certificate c : certificateMapper.selectList(new QueryWrapper<Certificate>()
                .select("uuid", "ca_uuid", "cert"))) {
            if ( known.contains(SSL + "|" + c.getUuid()) || c.getCaUuid() == null ) {
                continue;
            }
            try {
                insertSerial(c.getCaUuid(), CertUtils.parseCertificate(c.getCert()), SSL, c.getUuid());
                added++;
            } catch ( Exception e ) {
                log.warn("Cannot backfill the serial of certificate {}: {}", c.getUuid(), e.getMessage());
            }
        }
        if ( added > 0 ) {
            log.info("Recorded the serial numbers of {} existing certificates", added);
        }
        return added;
    }

    // ------------------------------------------------------------------ revocation

    /**
     * Revoke a certificate (or CA). Permission checks are the caller's job.
     *
     * @param reason         RFC 5280 CRLReason code
     * @param invalidityDate only meaningful for key compromise
     * @param byUid          acting user
     * @param allVersions    also revoke every earlier version sharing the key; forced for key / CA compromise
     * @return serial numbers newly revoked
     */
    public List<String> revoke(String targetType, String targetUuid, int reason, LocalDateTime invalidityDate,
                               Integer byUid, boolean allVersions) {
        Set<Integer> allowed = SSL.equals(targetType) ? SSL_REASONS : CA_REASONS;
        if ( !allowed.contains(reason) ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(),
                    "Unsupported revocation reason: " + reason);
        }
        if ( invalidityDate != null && reason != KEY_COMPROMISE && reason != CA_COMPROMISE ) {
            invalidityDate = null;
        }
        String current = currentSerial(targetType, targetUuid);
        // A leaked key also compromises every earlier version, which carries the same key
        boolean every = allVersions || reason == KEY_COMPROMISE || reason == CA_COMPROMISE;
        List<CertSerial> serials = serialMapper.selectList(new QueryWrapper<CertSerial>()
                .eq("target_type", targetType).eq("target_uuid", targetUuid));
        if ( !every ) {
            serials = serials.stream().filter(s -> s.getSerialHex().equals(current)).toList();
        }
        if ( serials.isEmpty() ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(),
                    "The certificate was not issued by a CA on this platform and cannot be revoked here.");
        }
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.MILLIS);
        List<String> revoked = new ArrayList<>();
        Set<String> issuers = new LinkedHashSet<>();
        for (CertSerial s : serials) {
            if ( s.getIssuerUuid().equals(s.getTargetUuid()) && CA.equals(targetType) ) {
                // A self-signed root cannot be put on a CRL it signs itself
                continue;
            }
            try {
                revocationMapper.insert(new Revocation(null, s.getIssuerUuid(), s.getSerialHex(), targetType,
                        targetUuid, reason, now, invalidityDate, s.getNotAfter(), byUid));
                revoked.add(s.getSerialHex());
                issuers.add(s.getIssuerUuid());
            } catch ( DuplicateKeyException e ) {
                // already revoked
            }
        }
        if ( revoked.isEmpty() && serials.stream().allMatch(s -> s.getIssuerUuid().equals(s.getTargetUuid())) ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(),
                    "A root CA cannot be revoked; remove it from the trust stores that contain it instead.");
        }
        if ( revoked.isEmpty() ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(),
                    "The certificate is already revoked.");
        }
        // Publish at once (BR 4.9.7: within 24 hours)
        issuers.forEach(this::regenerateQuietly);
        return revoked;
    }

    /**
     * Revoke one specific version (used when a renewal supersedes it)
     */
    public void revokeSerial(String targetType, String targetUuid, String serialHex, int reason, Integer byUid) {
        CertSerial s = serialMapper.selectOne(new QueryWrapper<CertSerial>()
                .eq("target_type", targetType).eq("target_uuid", targetUuid).eq("serial_hex", serialHex)
                .last("LIMIT 1"), false);
        if ( s == null ) {
            return;
        }
        try {
            revocationMapper.insert(new Revocation(null, s.getIssuerUuid(), serialHex, targetType, targetUuid, reason,
                    LocalDateTime.now().truncatedTo(ChronoUnit.MILLIS), null, s.getNotAfter(), byUid));
            regenerateQuietly(s.getIssuerUuid());
        } catch ( DuplicateKeyException e ) {
            // already revoked
        }
    }

    /** Serial number of the version currently stored */
    private String currentSerial(String targetType, String targetUuid) {
        try {
            String cert;
            if ( SSL.equals(targetType) ) {
                Certificate c = certificateMapper.selectOne(new QueryWrapper<Certificate>()
                        .select("cert").eq("uuid", targetUuid));
                cert = c == null ? null : c.getCert();
            } else {
                Ca c = caMapper.selectOne(new QueryWrapper<Ca>().select("cert").eq("uuid", targetUuid));
                cert = c == null ? null : c.getCert();
            }
            return cert == null ? null : CrlBuilder.hex(CertUtils.parseCertificate(cert).getSerialNumber());
        } catch ( Exception e ) {
            return null;
        }
    }

    /**
     * Status of the current version: null when not revoked
     */
    public Revocation status(String targetType, String targetUuid) {
        String current = currentSerial(targetType, targetUuid);
        if ( current == null ) {
            return null;
        }
        return revocationMapper.selectOne(new QueryWrapper<Revocation>()
                .eq("target_type", targetType).eq("target_uuid", targetUuid).eq("serial_hex", current)
                .last("LIMIT 1"), false);
    }

    /**
     * Refuse to renew a revoked certificate: the new version would carry the same key, but not be on the CRL
     */
    public void checkRenewable(String targetType, String targetUuid) {
        if ( status(targetType, targetUuid) != null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(),
                    "The certificate has been revoked and cannot be renewed. Request a new one instead.");
        }
    }

    /**
     * Revocations of the current versions of many certificates at once, for list pages
     */
    public Map<String, Revocation> statuses(String targetType, Map<String, String> uuidToCertBase64) {
        if ( uuidToCertBase64.isEmpty() ) {
            return Map.of();
        }
        Map<String, String> current = new HashMap<>();
        uuidToCertBase64.forEach((uuid, cert) -> {
            try {
                current.put(uuid, CrlBuilder.hex(CertUtils.parseCertificate(cert).getSerialNumber()));
            } catch ( Exception ignored ) {
                // unreadable certificate: no status
            }
        });
        Map<String, Revocation> out = new HashMap<>();
        for (Revocation r : revocationMapper.selectList(new QueryWrapper<Revocation>()
                .eq("target_type", targetType).in("target_uuid", uuidToCertBase64.keySet()))) {
            if ( r.getSerialHex().equals(current.get(r.getTargetUuid())) ) {
                out.put(r.getTargetUuid(), r);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ CRL

    /**
     * The current CRL of a CA, generated on first request. Null when the CA does not exist or cannot sign
     * (an imported CA without a usable key).
     */
    public CrlRow crl(String caUuid) {
        CrlRow row = crlMapper.selectById(caUuid);
        if ( row != null && row.getNextUpdate().isAfter(LocalDateTime.now()) ) {
            return row;
        }
        regenerateQuietly(caUuid);
        return crlMapper.selectById(caUuid);
    }

    private void regenerateQuietly(String caUuid) {
        try {
            regenerate(caUuid);
        } catch ( Exception e ) {
            log.error("Failed to sign the CRL of CA {}: {}", caUuid, e.getMessage());
        }
    }

    /**
     * Sign a new CRL. If another replica advanced the number in the meantime, its CRL is kept.
     *
     * @return whether this call stored a new CRL
     */
    public boolean regenerate(String caUuid) throws Exception {
        // Deleted CAs keep publishing until everything they issued has expired (BR 4.9.7)
        Ca ca = caMapper.selectOne(new QueryWrapper<Ca>().select("uuid", "cert", "privkey").eq("uuid", caUuid));
        if ( ca == null || ca.getPrivkey() == null ) {
            return false;
        }
        X509CertificateHolder caCert = CertUtils.parseCertificate(ca.getCert());
        CrlRow previous = crlMapper.selectById(caUuid);
        long number = previous == null ? 1 : previous.getCrlNumber() + 1;
        Duration validity = pkiExtensions.crlValidity();
        LocalDateTime thisUpdate = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        LocalDateTime nextUpdate = thisUpdate.plus(validity);
        // Expired certificates appear on at least one more CRL after they expire (RFC 5280 §3.3)
        List<CrlBuilder.Entry> entries = revocationMapper.selectList(new QueryWrapper<Revocation>()
                        .eq("issuer_uuid", caUuid)
                        .gt("not_after", thisUpdate.minus(validity))
                        .orderByAsc("id"))
                .stream()
                .map(r -> new CrlBuilder.Entry(new BigInteger(r.getSerialHex(), 16), date(r.getRevokedAt()),
                        r.getReason(), r.getInvalidityDate() == null ? null : date(r.getInvalidityDate())))
                .toList();
        byte[] der = CrlBuilder.build(caCert, CertUtils.parsePrivateKey(EncryptAndDecryptUtils.decrypt(ca.getPrivkey())),
                number, date(thisUpdate), date(nextUpdate), entries);
        CrlRow row = new CrlRow(caUuid, number, thisUpdate, nextUpdate, der, etag(der));
        if ( previous == null ) {
            try {
                return crlMapper.insert(row) == 1;
            } catch ( DuplicateKeyException e ) {
                return false;
            }
        }
        return crlMapper.update(row, new UpdateWrapper<CrlRow>()
                .eq("issuer_uuid", caUuid).eq("crl_number", previous.getCrlNumber())) == 1;
    }

    /**
     * Re-sign CRLs that are past half their validity, and sign the first CRL of new CAs. One replica only.
     */
    @Scheduled(cron = "${pki.crl-refresh-cron:0 7 * * * *}")
    public void refreshScheduled() {
        schedulerLock.runExclusively("crl-refresh", Duration.ofMinutes(30), this::refresh);
    }

    public int refresh() {
        Duration half = pkiExtensions.crlValidity().dividedBy(2);
        LocalDateTime threshold = LocalDateTime.now().plus(half);
        Map<String, CrlRow> crls = new HashMap<>();
        crlMapper.selectList(new QueryWrapper<CrlRow>().select("issuer_uuid", "crl_number", "next_update"))
                .forEach(r -> crls.put(r.getIssuerUuid(), r));
        int signed = 0;
        // Every CA with a key, including deleted ones that may still have valid certificates out there
        for (Ca ca : caMapper.selectList(new QueryWrapper<Ca>().select("uuid", "not_after", "deleted"))) {
            CrlRow row = crls.get(ca.getUuid());
            boolean expiredLongAgo = ca.getNotAfter() != null
                    && ca.getNotAfter().isBefore(LocalDateTime.now().minus(pkiExtensions.crlValidity()));
            if ( expiredLongAgo || (row != null && row.getNextUpdate().isAfter(threshold)) ) {
                continue;
            }
            try {
                if ( regenerate(ca.getUuid()) ) {
                    signed++;
                }
            } catch ( Exception e ) {
                log.error("Failed to refresh the CRL of CA {}: {}", ca.getUuid(), e.getMessage());
            }
        }
        if ( signed > 0 ) {
            log.info("Re-signed {} CRLs", signed);
        }
        return signed;
    }

    /**
     * The earliest nextUpdate of all published CRLs, for monitoring
     */
    public LocalDateTime earliestNextUpdate() {
        CrlRow row = crlMapper.selectOne(new QueryWrapper<CrlRow>().select("next_update")
                .orderByAsc("next_update").last("LIMIT 1"), false);
        return row == null ? null : row.getNextUpdate();
    }

    // ------------------------------------------------------------------ helpers

    private static String etag(byte[] der) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(der));
    }

    private static Date date(LocalDateTime t) {
        return Date.from(t.atZone(ZoneId.systemDefault()).toInstant());
    }

    private static LocalDateTime local(Date d) {
        return LocalDateTime.ofInstant(d.toInstant(), ZoneId.systemDefault());
    }
}
