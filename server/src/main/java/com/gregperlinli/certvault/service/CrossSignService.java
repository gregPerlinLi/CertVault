package com.gregperlinli.certvault.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.gregperlinli.certvault.certificate.CrossCertificateGenerator;
import com.gregperlinli.certvault.certificate.MobileConfig;
import com.gregperlinli.certvault.certificate.PkiExtensions;
import com.gregperlinli.certvault.constant.AccountTypeConstant;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.dto.PageDTO;
import com.gregperlinli.certvault.domain.entities.Ca;
import com.gregperlinli.certvault.domain.entities.CaCertificate;
import com.gregperlinli.certvault.domain.entities.CaCrossRequest;
import com.gregperlinli.certvault.domain.entities.Certificate;
import com.gregperlinli.certvault.domain.entities.Revocation;
import com.gregperlinli.certvault.domain.entities.User;
import com.gregperlinli.certvault.domain.exception.ParamValidateException;
import com.gregperlinli.certvault.mapper.CaCrossRequestMapper;
import com.gregperlinli.certvault.mapper.CaMapper;
import com.gregperlinli.certvault.mapper.CertificateMapper;
import com.gregperlinli.certvault.mapper.UserMapper;
import com.gregperlinli.certvault.message.MessageKind;
import com.gregperlinli.certvault.message.MessageStore;
import com.gregperlinli.certvault.security.IdentityProof;
import com.gregperlinli.certvault.security.IdentityVerifier;
import com.gregperlinli.certvault.utils.CertUtils;
import com.gregperlinli.certvault.utils.EncryptAndDecryptUtils;
import com.gregperlinli.certvault.utils.QueryUtils;
import org.bouncycastle.cert.X509CertificateHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Cross-signing between CAs of this platform: the issuer signs the subject's name and key, so devices trusting the
 * issuer's root also accept what the subject issued.
 * <p>
 * Whoever owns both CAs, and superadmins, sign at once. Owning one of them, an admin asks the owner of the other;
 * once that owner or a superadmin approves, the requester signs exactly what was approved, once.
 *
 * @author gregPerlinLi
 * @since 2026-12-24
 */
@Service
public class CrossSignService {

    public static final String PENDING = "PENDING";
    public static final String APPROVED = "APPROVED";
    public static final String REJECTED = "REJECTED";
    public static final String CANCELLED = "CANCELLED";
    public static final String USED = "USED";

    private static final Duration PENDING_FOR = Duration.ofDays(30);
    private static final Duration APPROVED_FOR = Duration.ofDays(7);
    private static final int MAX_DAYS = 7300;

    /** Levels below a root without a limit: what this platform issues at most */
    private static final int DEFAULT_LEVELS = 2;

    /** Reasons that concern one certificate; a leaked key concerns the whole CA */
    private static final Set<Integer> REASONS = Set.of(RevocationService.UNSPECIFIED,
            RevocationService.AFFILIATION_CHANGED, RevocationService.SUPERSEDED,
            RevocationService.CESSATION_OF_OPERATION, RevocationService.PRIVILEGE_WITHDRAWN);

    private final CaMapper caMapper;
    private final UserMapper userMapper;
    private final CertificateMapper sslMapper;
    private final CaCrossRequestMapper requestMapper;
    private final CaCertificateService certificates;
    private final CaPathFinder paths;
    private final RevocationService revocations;
    private final PkiExtensions pkiExtensions;
    private final IdentityVerifier identityVerifier;
    private final MessageStore messages;

    public CrossSignService(CaMapper caMapper, UserMapper userMapper, CertificateMapper sslMapper,
                            CaCrossRequestMapper requestMapper, CaCertificateService certificates, CaPathFinder paths,
                            RevocationService revocations, PkiExtensions pkiExtensions,
                            IdentityVerifier identityVerifier, MessageStore messages) {
        this.identityVerifier = identityVerifier;
        this.messages = messages;
        this.caMapper = caMapper;
        this.userMapper = userMapper;
        this.sslMapper = sslMapper;
        this.requestMapper = requestMapper;
        this.certificates = certificates;
        this.paths = paths;
        this.revocations = revocations;
        this.pkiExtensions = pkiExtensions;
    }

    /**
     * What to sign
     *
     * @param subjectUuid CA that gets the new certificate
     * @param issuerUuid  CA that signs it
     * @param expiry      days; shortened to what both CAs allow
     * @param renewal     replace the existing cross certificate between the two
     */
    public record Spec(String subjectUuid, String issuerUuid, Integer expiry, Boolean renewal) {

        boolean replaces() {
            return Boolean.TRUE.equals(renewal);
        }
    }

    /** A CA in lists, readable by admins who do not own it */
    public record CaRef(String uuid, String comment, String owner, String algorithm, LocalDateTime notBefore,
                        LocalDateTime notAfter, boolean root, boolean allowSubCa, boolean available, boolean mine) {
    }

    /**
     * What signing would do
     *
     * @param approver         owner to ask when the caller owns only one of the CAs, else null
     * @param issuerRoot       name of the root devices already have to trust
     * @param pathLen          levels of CAs allowed below the subject
     * @param subCas           CAs directly below the subject
     * @param certs            valid SSL certificates issued by the subject itself
     * @param renewable        a cross certificate between the two exists; only renewal is possible
     * @param appleUnsupported one of the CAs uses Ed25519, which Apple devices do not support
     */
    public record Preview(CaRef subject, CaRef issuer, String approver, String issuerRoot, LocalDateTime notAfter,
                          int pathLen, long subCas, long certs, boolean renewable, boolean appleUnsupported) {
    }

    public record CertInfo(String uuid, String caUuid, String caName, String issuerUuid, String issuerName, String kind,
                           String serial, String fingerprint, LocalDateTime notBefore, LocalDateTime notAfter,
                           boolean current, boolean published, LocalDateTime revokedAt, Integer revocationReason,
                           String cert) {
    }

    /**
     * @param certificates every certificate of the CA
     * @param signed       cross certificates it signed for other CAs
     */
    public record Certificates(List<CertInfo> certificates, List<CertInfo> signed) {
    }

    /**
     * @param status    also EXPIRED, when nobody answered or used it in time
     * @param canDecide the caller may approve or reject it
     * @param canSign   the caller requested it and it is approved
     */
    public record Request(String uuid, CaRef subject, CaRef issuer, Integer expiry, boolean renewal, String note,
                          String status, String requestedBy, LocalDateTime createdAt, LocalDateTime expiresAt,
                          String decidedBy, LocalDateTime decidedAt, String decisionNote, boolean canDecide,
                          boolean canSign, boolean canCancel) {
    }

    // ------------------------------------------------------------------ signing

    public Preview preview(String username, Spec spec) throws Exception {
        User user = user(username);
        Plan plan = plan(spec, false);
        Ca other = other(user, plan.subject, plan.issuer);
        Map<Integer, String> names = names(List.of(plan.subject, plan.issuer));
        return new Preview(ref(plan.subject, user, names), ref(plan.issuer, user, names),
                other == null ? null : names.get(other.getOwner()),
                MobileConfig.commonName(plan.issuerPath.anchor().holder().getSubject()), plan.notAfter, plan.pathLen,
                caMapper.selectCount(new QueryWrapper<Ca>().eq("parent_ca", spec.subjectUuid()).eq("deleted", false)),
                sslMapper.selectCount(new QueryWrapper<Certificate>().eq("ca_uuid", spec.subjectUuid())
                        .eq("deleted", false).gt("not_after", LocalDateTime.now())),
                plan.existing, "Ed25519".equals(plan.subject.getAlgorithm()) || "Ed25519".equals(plan.issuer.getAlgorithm()));
    }

    @Transactional(rollbackFor = Exception.class)
    public CertInfo sign(String username, Spec spec, IdentityProof proof) throws Exception {
        User user = authenticate(username, proof);
        Plan plan = plan(spec, true);
        if ( other(user, plan.subject, plan.issuer) != null ) {
            throw forbidden("One of the CAs is not yours. Ask its owner for approval first.");
        }
        return issue(user, spec, plan);
    }

    private CertInfo issue(User user, Spec spec, Plan plan) throws Exception {
        X509CertificateHolder subject = CertUtils.parseCertificate(plan.subject.getCert());
        X509CertificateHolder issuer = CertUtils.parseCertificate(plan.issuer.getCert());
        X509CertificateHolder cert = CrossCertificateGenerator.generate(subject, issuer,
                CertUtils.parsePrivateKey(EncryptAndDecryptUtils.decrypt(plan.issuer.getPrivkey())),
                plan.issuer.getUuid(), plan.pathLen, date(LocalDateTime.now()), date(plan.notAfter), pkiExtensions.options());
        String encoded = CrossCertificateGenerator.encode(cert);
        List<CaPathFinder.Step> steps = new ArrayList<>();
        steps.add(new CaPathFinder.Step(plan.subject, encoded, cert, true));
        steps.addAll(plan.issuerPath.steps());
        if ( !CaPathFinder.valid(new CaPathFinder.Path(steps), null) ) {
            throw invalid("The new certificate would not validate up to the root of the signing CA, so it was not saved.");
        }
        List<CaCertificate> replaced = certificates.activeCross(spec.subjectUuid(), spec.issuerUuid());
        CaCertificate row = certificates.addCross(spec.subjectUuid(), spec.issuerUuid(), cert, encoded, user.getId());
        revocations.recordCrossSerial(spec.issuerUuid(), spec.subjectUuid(), cert);
        // Deployed chains keep working with the replaced one until it expires
        replaced.forEach(c -> certificates.publish(c, false));
        return info(row, Map.of(plan.subject.getUuid(), plan.subject.getComment(),
                plan.issuer.getUuid(), plan.issuer.getComment()));
    }

    private static final class Plan {
        Ca subject;
        Ca issuer;
        CaPathFinder.Path issuerPath;
        int pathLen;
        LocalDateTime notAfter;
        boolean existing;
    }

    /** Check whether the issuer can sign the subject, and work out the limits of the certificate */
    private Plan plan(Spec spec, boolean strict) throws Exception {
        if ( spec.subjectUuid() == null || spec.issuerUuid() == null || spec.expiry() == null
                || spec.expiry() < 1 || spec.expiry() > MAX_DAYS ) {
            throw invalid("Two CAs and a validity between 1 and " + MAX_DAYS + " days are needed.");
        }
        if ( spec.subjectUuid().equals(spec.issuerUuid()) ) {
            throw invalid("A CA cannot cross-sign itself.");
        }
        Plan p = new Plan();
        p.subject = usable(spec.subjectUuid());
        p.issuer = usable(spec.issuerUuid());
        X509CertificateHolder subject = CertUtils.parseCertificate(p.subject.getCert());
        X509CertificateHolder issuer = CertUtils.parseCertificate(p.issuer.getCert());
        if ( subject.getSubjectPublicKeyInfo().equals(issuer.getSubjectPublicKeyInfo())
                || subject.getSubject().equals(issuer.getSubject()) ) {
            throw invalid("The two CAs have the same name or key.");
        }
        if ( p.issuer.getUuid().equals(p.subject.getParentCa()) ) {
            throw invalid("The CA is already issued by the selected CA.");
        }
        p.issuerPath = paths.defaultPath(p.issuer.getUuid()).orElseThrow();
        if ( p.issuerPath.steps().stream().anyMatch(s -> s.ca().getUuid().equals(p.subject.getUuid())) ) {
            throw invalid("The signing CA is below the CA to be signed.");
        }
        int levels = paths.levelsBelow(p.issuer.getUuid());
        if ( levels == 0 ) {
            throw invalid("The signing CA is not allowed to sign other CAs.");
        }
        int existing = paths.existingLevels(p.subject.getUuid());
        if ( existing > levels - 1 ) {
            throw invalid("The signing CA allows too few levels: the CA to be signed has " + existing
                    + " levels of CAs below it, which would stop working on this path.");
        }
        int own = paths.levelsBelow(p.subject.getUuid());
        p.pathLen = Math.min(own == Integer.MAX_VALUE ? Math.max(DEFAULT_LEVELS, existing) : own, levels - 1);
        p.notAfter = LocalDateTime.now().plusDays(spec.expiry()).truncatedTo(ChronoUnit.SECONDS);
        for ( X509CertificateHolder c : List.of(subject, issuer) ) {
            LocalDateTime end = CaCertificateService.local(c.getNotAfter());
            p.notAfter = end.isBefore(p.notAfter) ? end : p.notAfter;
        }
        p.existing = !certificates.activeCross(p.subject.getUuid(), p.issuer.getUuid()).isEmpty();
        if ( strict && p.existing && !spec.replaces() ) {
            throw invalid("The CA already has a valid cross certificate from the selected CA.");
        }
        return p;
    }

    private Ca usable(String uuid) {
        Ca ca = ca(uuid);
        LocalDateTime now = LocalDateTime.now();
        if ( !ca.getAvailable() || ca.getNotAfter().isBefore(now) || ca.getNotBefore().isAfter(now)
                || revocations.status(RevocationService.CA, uuid) != null ) {
            throw invalid("The CA \"" + ca.getComment() + "\" is disabled, expired or revoked.");
        }
        return ca;
    }

    // ------------------------------------------------------------------ requests

    /** CAs that can take part, including those of other admins, whom the caller can ask */
    public PageDTO<CaRef> candidates(String username, String keyword, int page, int limit) {
        User user = user(username);
        LocalDateTime now = LocalDateTime.now();
        QueryWrapper<Ca> query = new QueryWrapper<Ca>().eq("deleted", false).eq("available", true)
                .gt("not_after", now);
        if ( QueryUtils.hasText(keyword) ) {
            List<Integer> owners = userMapper.selectList(new QueryWrapper<User>().select("id")
                    .like("username", keyword.trim())).stream().map(User::getId).toList();
            QueryUtils.search(query, keyword, "owner", owners, "uuid", "comment");
        }
        Page<Ca> result = caMapper.selectPage(new Page<>(page, Math.clamp(limit, 1, 100)), query.orderByAsc("id"));
        Map<Integer, String> names = names(result.getRecords());
        return new PageDTO<>(result.getTotal(), result.getRecords().stream().map(c -> ref(c, user, names)).toList());
    }

    @Transactional(rollbackFor = Exception.class)
    public Request request(String username, Spec spec, String note) throws Exception {
        User user = user(username);
        Plan plan = plan(spec, true);
        Ca other = other(user, plan.subject, plan.issuer);
        if ( other == null ) {
            throw invalid("Both CAs are yours to use, no approval is needed.");
        }
        if ( requestMapper.exists(new QueryWrapper<CaCrossRequest>().eq("requested_by", user.getId())
                .eq("subject_uuid", spec.subjectUuid()).eq("issuer_uuid", spec.issuerUuid())
                .in("status", PENDING, APPROVED).gt("expires_at", LocalDateTime.now())) ) {
            throw invalid("You already have an open request for these CAs.");
        }
        LocalDateTime now = now();
        CaCrossRequest r = new CaCrossRequest().setUuid(UUID.randomUUID().toString()).setSubjectUuid(spec.subjectUuid())
                .setIssuerUuid(spec.issuerUuid()).setExpiryDays(spec.expiry()).setRenewal(spec.replaces())
                .setNote(cut(note)).setStatus(PENDING).setRequestedBy(user.getId()).setCreatedAt(now)
                .setExpiresAt(now.plus(PENDING_FOR));
        requestMapper.insert(r);
        Map<String, Object> data = about(r, user, r.getNote());
        data.put("days", r.getExpiryDays());
        messages.post(List.of(other.getOwner()), MessageKind.CROSS_REQUEST, r.getUuid(), data);
        return view(List.of(r), user).getFirst();
    }

    /** Requests the caller made or may decide on, newest first; superadmins see all */
    public PageDTO<Request> requests(String username, boolean open, int page, int limit) {
        User user = user(username);
        QueryWrapper<CaCrossRequest> query = visible(user);
        if ( open ) {
            query.in("status", PENDING, APPROVED).gt("expires_at", LocalDateTime.now());
        }
        Page<CaCrossRequest> result = requestMapper.selectPage(new Page<>(page, Math.clamp(limit, 1, 100)),
                query.orderByDesc("created_at"));
        return new PageDTO<>(result.getTotal(), view(result.getRecords(), user));
    }

    /** Requests waiting for the caller: to decide, or approved and to be signed */
    public long waiting(String username) {
        User user = user(username);
        List<CaCrossRequest> open = requestMapper.selectList(visible(user).in("status", PENDING, APPROVED)
                .gt("expires_at", LocalDateTime.now()).last("LIMIT 200"));
        return view(open, user).stream()
                .filter(r -> r.canSign() || (PENDING.equals(r.status()) && r.canDecide())).count();
    }

    private QueryWrapper<CaCrossRequest> visible(User user) {
        QueryWrapper<CaCrossRequest> query = new QueryWrapper<>();
        if ( !superadmin(user) ) {
            List<String> own = caMapper.selectList(new QueryWrapper<Ca>().select("uuid").eq("owner", user.getId()))
                    .stream().map(Ca::getUuid).toList();
            query.and(w -> {
                w.eq("requested_by", user.getId());
                if ( !own.isEmpty() ) {
                    w.or().in("subject_uuid", own).or().in("issuer_uuid", own);
                }
            });
        }
        return query;
    }

    @Transactional(rollbackFor = Exception.class)
    public Request decide(String username, String uuid, boolean approve, String note) throws Exception {
        User user = user(username);
        CaCrossRequest r = open(uuid);
        if ( !mayDecide(user, r, ca(r.getSubjectUuid()), ca(r.getIssuerUuid())) ) {
            throw forbidden("Only the owner of the other CA or a superadmin can answer this request.");
        }
        if ( approve ) {
            if ( !PENDING.equals(r.getStatus()) ) {
                throw invalid("The request was already answered.");
            }
            plan(spec(r), true);
        }
        LocalDateTime now = now();
        // An approval can still be withdrawn until it is used
        change(r, new UpdateWrapper<CaCrossRequest>().set("status", approve ? APPROVED : REJECTED)
                .set("decided_by", user.getId()).set("decided_at", now).set("decision_note", cut(note))
                .set(approve, "expires_at", now.plus(APPROVED_FOR)));
        messages.settle(uuid, MessageKind.CROSS_REQUEST, MessageKind.CROSS_APPROVED);
        Map<String, Object> data = about(r, user, cut(note));
        data.put("withdrawn", APPROVED.equals(r.getStatus()) ? true : null);
        messages.post(List.of(r.getRequestedBy()), approve ? MessageKind.CROSS_APPROVED : MessageKind.CROSS_REJECTED,
                uuid, data);
        return view(List.of(requestMapper.selectById(uuid)), user).getFirst();
    }

    @Transactional(rollbackFor = Exception.class)
    public Request cancel(String username, String uuid) {
        User user = user(username);
        CaCrossRequest r = open(uuid);
        if ( !Objects.equals(r.getRequestedBy(), user.getId()) ) {
            throw forbidden("The request is not yours.");
        }
        change(r, new UpdateWrapper<CaCrossRequest>().set("status", CANCELLED));
        messages.settle(uuid, MessageKind.CROSS_REQUEST, MessageKind.CROSS_APPROVED);
        return view(List.of(requestMapper.selectById(uuid)), user).getFirst();
    }

    /** Sign what was approved */
    @Transactional(rollbackFor = Exception.class)
    public CertInfo signApproved(String username, String uuid, IdentityProof proof) throws Exception {
        User user = authenticate(username, proof);
        CaCrossRequest r = open(uuid);
        if ( !Objects.equals(r.getRequestedBy(), user.getId()) ) {
            throw forbidden("The request is not yours.");
        }
        if ( !APPROVED.equals(r.getStatus()) ) {
            throw invalid("The request has not been approved yet.");
        }
        Spec spec = spec(r);
        Plan plan = plan(spec, true);
        // The approval covers the other CA only
        if ( !superadmin(user) && !owns(user, plan.subject) && !owns(user, plan.issuer) ) {
            throw forbidden("Neither of the CAs is yours.");
        }
        change(r, new UpdateWrapper<CaCrossRequest>().set("status", USED));
        messages.settle(uuid, MessageKind.CROSS_APPROVED);
        return issue(user, spec, plan);
    }

    private CaCrossRequest open(String uuid) {
        CaCrossRequest r = requestMapper.selectById(uuid);
        if ( r == null ) {
            throw missing("The request does not exist.");
        }
        if ( !Set.of(PENDING, APPROVED).contains(r.getStatus()) || !r.getExpiresAt().isAfter(LocalDateTime.now()) ) {
            throw invalid("The request is closed or has expired.");
        }
        return r;
    }

    /** Only if nobody else changed it in the meantime */
    private void change(CaCrossRequest r, UpdateWrapper<CaCrossRequest> update) {
        if ( requestMapper.update(update.eq("uuid", r.getUuid()).eq("status", r.getStatus())) != 1 ) {
            throw invalid("The request was changed in the meantime. Reload and try again.");
        }
    }

    private boolean mayDecide(User user, CaCrossRequest r, Ca subject, Ca issuer) {
        if ( Objects.equals(r.getRequestedBy(), user.getId()) ) {
            return false;
        }
        return superadmin(user) || java.util.stream.Stream.of(subject, issuer).filter(Objects::nonNull)
                .anyMatch(c -> owns(user, c) && !Objects.equals(c.getOwner(), r.getRequestedBy()));
    }

    private List<Request> view(List<CaCrossRequest> rows, User user) {
        if ( rows.isEmpty() ) {
            return List.of();
        }
        Set<String> uuids = new HashSet<>();
        Set<Integer> uids = new HashSet<>();
        for ( CaCrossRequest r : rows ) {
            uuids.add(r.getSubjectUuid());
            uuids.add(r.getIssuerUuid());
            uids.add(r.getRequestedBy());
            if ( r.getDecidedBy() != null ) {
                uids.add(r.getDecidedBy());
            }
        }
        // Deleted CAs included: finished requests keep their names
        Map<String, Ca> cas = caMapper.selectList(new QueryWrapper<Ca>().in("uuid", uuids)).stream()
                .collect(Collectors.toMap(Ca::getUuid, c -> c));
        cas.values().forEach(c -> uids.add(c.getOwner()));
        Map<Integer, String> names = usernames(uids);
        LocalDateTime now = LocalDateTime.now();
        return rows.stream().map(r -> {
            Ca subject = cas.get(r.getSubjectUuid());
            Ca issuer = cas.get(r.getIssuerUuid());
            boolean isOpen = Set.of(PENDING, APPROVED).contains(r.getStatus());
            boolean expired = isOpen && !r.getExpiresAt().isAfter(now);
            boolean live = isOpen && !expired;
            boolean mine = Objects.equals(r.getRequestedBy(), user.getId());
            return new Request(r.getUuid(), ref(subject, user, names), ref(issuer, user, names), r.getExpiryDays(),
                    r.getRenewal(), r.getNote(), expired ? "EXPIRED" : r.getStatus(), names.get(r.getRequestedBy()),
                    r.getCreatedAt(), r.getExpiresAt(), names.get(r.getDecidedBy()), r.getDecidedAt(), r.getDecisionNote(),
                    live && mayDecide(user, r, subject, issuer), live && mine && APPROVED.equals(r.getStatus()), live && mine);
        }).toList();
    }

    /** Status of requests by UUID, those that do not exist left out */
    public Map<String, String> statuses(Collection<String> uuids) {
        LocalDateTime now = LocalDateTime.now();
        return uuids.isEmpty() ? Map.of() : requestMapper.selectByIds(uuids).stream().collect(Collectors.toMap(
                CaCrossRequest::getUuid, r -> Set.of(PENDING, APPROVED).contains(r.getStatus())
                        && !r.getExpiresAt().isAfter(now) ? "EXPIRED" : r.getStatus()));
    }

    private Map<String, Object> about(CaCrossRequest r, User by, String note) {
        Map<String, Object> data = new HashMap<>();
        data.put("subject", ca(r.getSubjectUuid()).getComment());
        data.put("issuer", ca(r.getIssuerUuid()).getComment());
        data.put("by", by.getUsername());
        data.put("note", note);
        return data;
    }

    private static Spec spec(CaCrossRequest r) {
        return new Spec(r.getSubjectUuid(), r.getIssuerUuid(), r.getExpiryDays(), r.getRenewal());
    }

    // ------------------------------------------------------------------ certificates of a CA

    public Certificates certificates(String username, String caUuid) {
        User user = user(username);
        Ca ca = ca(caUuid);
        if ( !owns(user, ca) && !superadmin(user) ) {
            throw forbidden("The CA is not yours.");
        }
        List<CaCertificate> own = certificates.of(caUuid);
        List<CaCertificate> signed = certificates.crossSignedBy(caUuid);
        Set<String> uuids = new HashSet<>(Set.of(caUuid));
        own.stream().map(CaCertificate::getIssuerUuid).filter(Objects::nonNull).forEach(uuids::add);
        signed.forEach(c -> uuids.add(c.getCaUuid()));
        Map<String, String> names = caMapper.selectList(new QueryWrapper<Ca>().select("uuid", "comment").in("uuid", uuids))
                .stream().collect(Collectors.toMap(Ca::getUuid, Ca::getComment));
        return new Certificates(own.stream().map(c -> info(c, names)).toList(),
                signed.stream().map(c -> info(c, names)).toList());
    }

    /** A cross-signing in use */
    public record Link(CertInfo certificate, CaRef subject, CaRef issuer) {
    }

    /** Cross-signings in use (or expired within 30 days) that involve a CA of the caller; superadmins see all */
    public List<Link> links(String username) {
        User user = user(username);
        List<CaCertificate> rows = certificates.publishedCross(LocalDateTime.now().minusDays(30));
        Set<String> uuids = new HashSet<>();
        rows.forEach(c -> uuids.addAll(List.of(c.getCaUuid(), c.getIssuerUuid())));
        if ( uuids.isEmpty() ) {
            return List.of();
        }
        Map<String, Ca> cas = caMapper.selectList(new QueryWrapper<Ca>().in("uuid", uuids).eq("deleted", false)).stream()
                .collect(Collectors.toMap(Ca::getUuid, c -> c));
        Map<Integer, String> names = names(List.copyOf(cas.values()));
        return rows.stream().filter(c -> {
            Ca subject = cas.get(c.getCaUuid());
            Ca issuer = cas.get(c.getIssuerUuid());
            return subject != null && issuer != null && (superadmin(user) || owns(user, subject) || owns(user, issuer));
        }).map(c -> {
            Ca subject = cas.get(c.getCaUuid());
            Ca issuer = cas.get(c.getIssuerUuid());
            return new Link(info(c, Map.of(subject.getUuid(), subject.getComment(), issuer.getUuid(), issuer.getComment())),
                    ref(subject, user, names), ref(issuer, user, names));
        }).toList();
    }

    /** Use a cross certificate in exported chains, or stop using it */
    public CertInfo publish(String username, String caUuid, String certUuid, boolean published) {
        CaCertificate c = cross(username, caUuid, certUuid);
        certificates.publish(c, published);
        return info(c.setPublished(published), Map.of());
    }

    /** Revoke one cross certificate; the CA itself keeps working */
    public CertInfo revoke(String username, String caUuid, String certUuid, int reason) {
        CaCertificate c = cross(username, caUuid, certUuid);
        // A root cannot be revoked as a whole, so a leaked key is reported on each of its cross certificates
        boolean leaked = reason == RevocationService.KEY_COMPROMISE || reason == RevocationService.CA_COMPROMISE;
        if ( !REASONS.contains(reason) && !(leaked && ca(caUuid).getParentCa() == null) ) {
            throw invalid("If the key of the CA is compromised, revoke the CA itself.");
        }
        if ( certificates.revocation(c) != null ) {
            throw invalid("The certificate is already revoked.");
        }
        revocations.revokeSerial(RevocationService.CA, caUuid, c.getSerialHex(), reason, user(username).getId());
        return info(c, Map.of());
    }

    /** Either side can end a cross-signing */
    private CaCertificate cross(String username, String caUuid, String certUuid) {
        User user = user(username);
        CaCertificate c = certificates.get(caUuid, certUuid);
        if ( c == null || !CaCertificateService.CROSS.equals(c.getKind()) ) {
            throw missing("The cross certificate does not exist.");
        }
        boolean allowed = superadmin(user) || caMapper.exists(new QueryWrapper<Ca>()
                .in("uuid", List.of(c.getCaUuid(), c.getIssuerUuid())).eq("owner", user.getId()));
        if ( !allowed ) {
            throw forbidden("The CA is not yours.");
        }
        return c;
    }

    private CertInfo info(CaCertificate c, Map<String, String> names) {
        Revocation r = certificates.revocation(c);
        return new CertInfo(c.getUuid(), c.getCaUuid(), names.get(c.getCaUuid()), c.getIssuerUuid(),
                c.getIssuerUuid() == null ? null : names.get(c.getIssuerUuid()), c.getKind(), c.getSerialHex(),
                c.getFingerprint(), c.getNotBefore(), c.getNotAfter(), c.getIsCurrent(), c.getPublished(),
                r == null ? null : r.getRevokedAt(), r == null ? null : r.getReason(), c.getCert());
    }

    // ------------------------------------------------------------------ helpers

    /** The CA whose owner has to agree, null when the user may use both; refuses when neither is the user's */
    private static Ca other(User user, Ca subject, Ca issuer) {
        if ( superadmin(user) || (owns(user, subject) && owns(user, issuer)) ) {
            return null;
        }
        if ( !owns(user, subject) && !owns(user, issuer) ) {
            throw forbidden("Neither of the CAs is yours.");
        }
        return owns(user, subject) ? issuer : subject;
    }

    private User authenticate(String username, IdentityProof proof) {
        User user = user(username);
        identityVerifier.verify(user, proof);
        return user;
    }

    private User user(String username) {
        User user = userMapper.selectOne(new QueryWrapper<User>().eq("username", username).eq("deleted", false));
        if ( user == null ) {
            throw missing("The user does not exist.");
        }
        return user;
    }

    private Ca ca(String uuid) {
        Ca ca = caMapper.selectOne(new QueryWrapper<Ca>().eq("uuid", uuid).eq("deleted", false));
        if ( ca == null ) {
            throw missing("The CA does not exist.");
        }
        return ca;
    }

    private static boolean owns(User user, Ca ca) {
        return Objects.equals(ca.getOwner(), user.getId());
    }

    private static boolean superadmin(User user) {
        return user.getRole() == AccountTypeConstant.SUPERADMIN.getAccountType();
    }

    private Map<Integer, String> names(List<Ca> cas) {
        return usernames(cas.stream().map(Ca::getOwner).collect(Collectors.toSet()));
    }

    private Map<Integer, String> usernames(Set<Integer> uids) {
        Map<Integer, String> names = new HashMap<>();
        if ( !uids.isEmpty() ) {
            userMapper.selectByIds(uids).forEach(u -> names.put(u.getId(), u.getUsername()));
        }
        return names;
    }

    private static CaRef ref(Ca ca, User user, Map<Integer, String> names) {
        return ca == null ? null : new CaRef(ca.getUuid(), ca.getComment(), names.get(ca.getOwner()), ca.getAlgorithm(),
                ca.getNotBefore(), ca.getNotAfter(), ca.getParentCa() == null, Boolean.TRUE.equals(ca.getAllowSubCa()),
                Boolean.TRUE.equals(ca.getAvailable()), owns(user, ca));
    }

    private static String cut(String s) {
        return s == null || s.isBlank() ? null : s.strip().substring(0, Math.min(s.strip().length(), 500));
    }

    private static LocalDateTime now() {
        return LocalDateTime.now().truncatedTo(ChronoUnit.MILLIS);
    }

    private static Date date(LocalDateTime t) {
        return Date.from(t.atZone(java.time.ZoneId.systemDefault()).toInstant());
    }

    private static ParamValidateException invalid(String msg) {
        return new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), msg);
    }

    private static ParamValidateException forbidden(String msg) {
        return new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(), msg);
    }

    private static ParamValidateException missing(String msg) {
        return new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), msg);
    }
}
