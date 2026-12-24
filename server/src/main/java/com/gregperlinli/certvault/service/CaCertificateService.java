package com.gregperlinli.certvault.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.gregperlinli.certvault.certificate.CrlBuilder;
import com.gregperlinli.certvault.domain.entities.Ca;
import com.gregperlinli.certvault.domain.entities.CaCertificate;
import com.gregperlinli.certvault.domain.entities.Revocation;
import com.gregperlinli.certvault.mapper.CaCertificateMapper;
import com.gregperlinli.certvault.mapper.CaMapper;
import com.gregperlinli.certvault.mapper.RevocationMapper;
import com.gregperlinli.certvault.utils.CertUtils;
import com.gregperlinli.certvault.utils.SchedulerLock;
import lombok.extern.slf4j.Slf4j;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cms.CMSAbsentContent;
import org.bouncycastle.cms.CMSSignedDataGenerator;
import org.bouncycastle.util.CollectionStore;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.security.MessageDigest;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Every certificate of the CAs: {@code ca.cert} stays the current one, this table adds earlier versions and
 * cross-signed certificates.
 *
 * @author gregPerlinLi
 * @since 2026-12-24
 */
@Slf4j
@Service
public class CaCertificateService {

    /** Self-signed root */
    public static final String SELF = "SELF";
    /** Issued by the parent CA */
    public static final String PARENT = "PARENT";
    /** Imported, issued outside this platform */
    public static final String EXTERNAL = "EXTERNAL";
    public static final String CROSS = "CROSS";

    private final CaMapper caMapper;
    private final CaCertificateMapper certificateMapper;
    private final RevocationMapper revocationMapper;
    private final SchedulerLock schedulerLock;

    public CaCertificateService(CaMapper caMapper, CaCertificateMapper certificateMapper,
                                RevocationMapper revocationMapper, SchedulerLock schedulerLock) {
        this.caMapper = caMapper;
        this.certificateMapper = certificateMapper;
        this.revocationMapper = revocationMapper;
        this.schedulerLock = schedulerLock;
    }

    /**
     * Record the current certificate of a CA after it was created or renewed. Never fails: {@link #syncAll} catches up.
     */
    public void sync(Ca ca) {
        try {
            X509CertificateHolder cert = CertUtils.parseCertificate(ca.getCert());
            String fingerprint = fingerprint(cert);
            CaCertificate known = certificateMapper.selectOne(new QueryWrapper<CaCertificate>()
                    .eq("ca_uuid", ca.getUuid()).eq("fingerprint", fingerprint), false);
            if ( known != null && known.getIsCurrent() ) {
                return;
            }
            certificateMapper.update(new UpdateWrapper<CaCertificate>().eq("ca_uuid", ca.getUuid())
                    .eq("is_current", true).set("is_current", false));
            if ( known != null ) {
                certificateMapper.updateById(known.setIsCurrent(true));
                return;
            }
            boolean self = ca.getParentCa() == null && CertUtils.isSelfSigned(cert);
            certificateMapper.insert(row(ca.getUuid(), self ? ca.getUuid() : ca.getParentCa(),
                    self ? SELF : ca.getParentCa() == null ? EXTERNAL : PARENT, cert, ca.getCert())
                    .setIsCurrent(true).setCreatedBy(ca.getOwner()));
        } catch ( DuplicateKeyException e ) {
            // Recorded by another replica at the same time
        } catch ( Exception e ) {
            log.error("Failed to record the certificate of CA {}: {}", ca.getUuid(), e.getMessage());
        }
    }

    public CaCertificate addCross(String caUuid, String issuerUuid, X509CertificateHolder cert, String encoded, Integer uid)
            throws Exception {
        CaCertificate row = row(caUuid, issuerUuid, CROSS, cert, encoded).setIsCurrent(false).setCreatedBy(uid);
        certificateMapper.insert(row);
        return row;
    }

    private static CaCertificate row(String caUuid, String issuerUuid, String kind, X509CertificateHolder cert,
                                     String encoded) throws Exception {
        return new CaCertificate().setUuid(UUID.randomUUID().toString()).setCaUuid(caUuid).setIssuerUuid(issuerUuid)
                .setKind(kind).setCert(encoded).setFingerprint(fingerprint(cert))
                .setSerialHex(CrlBuilder.hex(cert.getSerialNumber()))
                .setNotBefore(local(cert.getNotBefore())).setNotAfter(local(cert.getNotAfter())).setPublished(true)
                .setCreatedAt(LocalDateTime.now().truncatedTo(ChronoUnit.MILLIS));
    }

    @EventListener(ApplicationReadyEvent.class)
    public void syncOnStartup() {
        schedulerLock.runExclusively("ca-certificate-sync", Duration.ofMinutes(5), this::syncAll);
    }

    /** Also covers CAs renewed by a replica still running an older version during an upgrade */
    @Scheduled(cron = "0 23 * * * *")
    public void syncScheduled() {
        schedulerLock.runExclusively("ca-certificate-sync", Duration.ofMinutes(5), this::syncAll);
    }

    public void syncAll() {
        caMapper.selectList(new QueryWrapper<Ca>().select("uuid", "parent_ca", "cert", "owner").eq("deleted", false))
                .forEach(this::sync);
    }

    /** Certificates of a CA, the current one first */
    public List<CaCertificate> of(String caUuid) {
        return certificateMapper.selectList(new QueryWrapper<CaCertificate>().eq("ca_uuid", caUuid)
                .orderByDesc("is_current").orderByDesc("not_after"));
    }

    /** Cross certificates a CA signed for others */
    public List<CaCertificate> crossSignedBy(String issuerUuid) {
        return certificateMapper.selectList(new QueryWrapper<CaCertificate>().eq("issuer_uuid", issuerUuid)
                .eq("kind", CROSS).orderByDesc("not_after"));
    }

    /** Published, unrevoked cross certificates that are valid now */
    public List<CaCertificate> publishedCross() {
        return publishedCross(LocalDateTime.now());
    }

    /** Published, unrevoked cross certificates ending after a time */
    public List<CaCertificate> publishedCross(LocalDateTime endingAfter) {
        return certificateMapper.selectList(new QueryWrapper<CaCertificate>().eq("kind", CROSS).eq("published", true)
                        .gt("not_after", endingAfter).orderByAsc("not_after"))
                .stream().filter(c -> revocation(c) == null).toList();
    }

    /** Usable cross certificates between two CAs */
    public List<CaCertificate> activeCross(String caUuid, String issuerUuid) {
        return certificateMapper.selectList(new QueryWrapper<CaCertificate>().eq("ca_uuid", caUuid)
                        .eq("issuer_uuid", issuerUuid).eq("kind", CROSS).eq("published", true)
                        .gt("not_after", LocalDateTime.now()))
                .stream().filter(c -> revocation(c) == null).toList();
    }

    public CaCertificate get(String caUuid, String uuid) {
        return certificateMapper.selectOne(new QueryWrapper<CaCertificate>().eq("uuid", uuid).eq("ca_uuid", caUuid));
    }

    public void publish(CaCertificate cert, boolean published) {
        certificateMapper.update(new UpdateWrapper<CaCertificate>().eq("uuid", cert.getUuid()).set("published", published));
    }

    public Revocation revocation(CaCertificate c) {
        return revocationMapper.selectOne(new QueryWrapper<Revocation>().eq("target_type", RevocationService.CA)
                .eq("target_uuid", c.getCaUuid()).eq("serial_hex", c.getSerialHex()).last("LIMIT 1"), false);
    }

    /**
     * Certs-only PKCS#7 of the certificates other CAs signed for a CA, or null when there is none. Roots are left out
     * (clients must get those another way) and so are certificates that no longer work.
     */
    public byte[] bundle(String caUuid) throws Exception {
        if ( !caMapper.exists(new QueryWrapper<Ca>().eq("uuid", caUuid).eq("deleted", false)) ) {
            return null;
        }
        List<X509CertificateHolder> certs = new ArrayList<>();
        for ( CaCertificate c : of(caUuid) ) {
            boolean listed = CROSS.equals(c.getKind()) ? c.getPublished() : c.getIsCurrent() && !SELF.equals(c.getKind());
            if ( listed && c.getNotAfter().isAfter(LocalDateTime.now()) && revocation(c) == null ) {
                certs.add(CertUtils.parseCertificate(c.getCert()));
            }
        }
        if ( certs.isEmpty() ) {
            return null;
        }
        CMSSignedDataGenerator generator = new CMSSignedDataGenerator();
        generator.addCertificates(new CollectionStore<>(certs));
        return generator.generate(new CMSAbsentContent()).getEncoded();
    }

    static String fingerprint(X509CertificateHolder cert) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(cert.getEncoded()));
    }

    static LocalDateTime local(Date d) {
        return LocalDateTime.ofInstant(d.toInstant(), ZoneId.systemDefault());
    }
}
