package com.gregperlinli.certvault.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.gregperlinli.certvault.audit.AuditAction;
import com.gregperlinli.certvault.audit.AuditEvent;
import com.gregperlinli.certvault.audit.AuditRecorder;
import com.gregperlinli.certvault.audit.AuditTargetType;
import com.gregperlinli.certvault.audit.AuditTargets;
import com.gregperlinli.certvault.config.properties.PkiProperties;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.dto.PageDTO;
import com.gregperlinli.certvault.domain.entities.Certificate;
import com.gregperlinli.certvault.domain.entities.CliRequest;
import com.gregperlinli.certvault.domain.entities.User;
import com.gregperlinli.certvault.domain.exception.LoginException;
import com.gregperlinli.certvault.domain.exception.ParamValidateException;
import com.gregperlinli.certvault.mapper.CertificateMapper;
import com.gregperlinli.certvault.mapper.CliRequestMapper;
import com.gregperlinli.certvault.mapper.UserMapper;
import com.gregperlinli.certvault.message.MessageKind;
import com.gregperlinli.certvault.message.MessageStore;
import com.gregperlinli.certvault.security.CertVaultPrincipal;
import com.gregperlinli.certvault.security.IdentityProof;
import com.gregperlinli.certvault.security.IdentityVerifier;
import com.gregperlinli.certvault.service.interfaces.ICertificateService;
import com.gregperlinli.certvault.utils.PrivkeySealer;
import com.gregperlinli.certvault.utils.SchedulerLock;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Private key exports asked for by the CertVault CLI and approved in the web UI.
 * <p>
 * The CLI sends a one-time public key with the certificates it wants. Only the user it is signed in as can approve,
 * with the password or a passkey. The keys are then encrypted for that public key and can be collected once, by the
 * API token or OAuth authorization that asked. They are never stored outside the certificate table.
 *
 * @author gregPerlinLi
 * @since 2026-12-28
 */
@Service
@Slf4j
public class CliRequestService {

    /** Page of the web UI; the request UUID follows. It only opens the dialog and gives access to nothing. */
    public static final String PAGE = "/dashboard/cli-requests?request=";

    public static final int MAX_CERTS = 20;

    private static final int MAX_PENDING = 20;

    /** To answer, and again to collect the keys once approved */
    private static final Duration TTL = Duration.ofMinutes(10);

    private static final int KEEP_DAYS = 30;

    static final String PENDING = "PENDING";
    static final String APPROVED = "APPROVED";
    static final String REJECTED = "REJECTED";
    static final String COLLECTED = "COLLECTED";
    static final String CANCELLED = "CANCELLED";
    static final String EXPIRED = "EXPIRED";

    @Resource
    CliRequestMapper cliRequestMapper;

    @Resource
    CertificateMapper certificateMapper;

    @Resource
    UserMapper userMapper;

    @Resource
    ICertificateService certificateService;

    @Resource
    IdentityVerifier identityVerifier;

    @Resource
    AuditRecorder auditRecorder;

    @Resource
    AuditTargets auditTargets;

    @Resource
    PkiProperties pkiProperties;

    @Resource
    SchedulerLock schedulerLock;

    @Resource
    TransactionTemplate transactionTemplate;

    @Resource
    MessageStore messages;

    /**
     * @param publicKey     raw X25519 public key, Base64
     * @param certUuids     SSL certificates to export the keys of
     * @param hostName      machine the CLI runs on, as it says
     * @param clientVersion version of the CLI, as it says
     */
    public record Create(String publicKey, List<String> certUuids, String hostName, String clientVersion) {
    }

    /**
     * What the CLI sees
     *
     * @param code compared by the user with the one in the web UI
     */
    public record Ticket(String uuid, String status, String code, String url, LocalDateTime expiresAt) {
    }

    public record Cert(String uuid, String comment, String algorithm, Integer keySize, LocalDateTime notAfter) {
    }

    /** What the user sees in the web UI */
    public record View(String uuid, String status, String code, List<Cert> certificates, String hostName,
                       String clientVersion, String requestIp, String signIn, String signInName,
                       LocalDateTime createdAt, LocalDateTime expiresAt, LocalDateTime decidedAt,
                       LocalDateTime collectedAt) {
    }

    /**
     * A private key only the CLI process that asked can read, see {@link PrivkeySealer}
     */
    public record SealedKey(String certUuid, String enc, String ciphertext) {
    }

    // ---- CLI ----

    public Ticket create(CertVaultPrincipal principal, Create body, String ip) {
        String credential = credential(principal);
        if ( body == null || body.certUuids() == null || body.certUuids().isEmpty() ) {
            throw invalid("At least one certificate is required.");
        }
        LinkedHashSet<String> certs = new LinkedHashSet<>(body.certUuids());
        if ( certs.size() > MAX_CERTS ) {
            throw invalid("At most " + MAX_CERTS + " certificates per request.");
        }
        byte[] key = PrivkeySealer.publicKey(body.publicKey());
        if ( key == null ) {
            throw invalid("publicKey must be a Base64 X25519 public key.");
        }
        for ( String cert : certs ) {
            // Same ownership rules as an export (throws when not allowed)
            certificateService.getCertificateCert(cert, principal.username());
        }
        LocalDateTime now = now();
        if ( cliRequestMapper.selectCount(new QueryWrapper<CliRequest>().eq("uid", principal.uid())
                .eq("status", PENDING).gt("expires_at", now)) >= MAX_PENDING ) {
            throw invalid("Too many requests are waiting for approval. Answer them in the web UI first.");
        }
        CliRequest r = new CliRequest();
        r.setUuid(UUID.randomUUID().toString());
        r.setUid(principal.uid());
        r.setCredential(credential);
        r.setSignIn(principal.oauth() != null ? "OAUTH" : "TOKEN");
        r.setSignInName(clean(principal.oauth() != null ? principal.oauth().clientName()
                : auditTargets.tokenName(principal.apiTokenUuid()), 128));
        r.setPublicKey(Base64.getEncoder().encodeToString(key));
        r.setCertUuids(String.join(",", certs));
        r.setHostName(clean(body.hostName(), 128));
        r.setClientVersion(clean(body.clientVersion(), 64));
        r.setRequestIp(ip);
        r.setStatus(PENDING);
        r.setCreatedAt(now);
        r.setExpiresAt(now.plus(TTL));
        cliRequestMapper.insert(r);
        messages.post(List.of(r.getUid()), MessageKind.CLI_REQUEST, r.getUuid(), Map.of());
        events(r, AuditAction.SSL_PRIVKEY_REQUEST).forEach(e ->
                auditRecorder.record(e.detail("host", r.getHostName())));
        return ticket(r);
    }

    public Ticket status(CertVaultPrincipal principal, String uuid) {
        return ticket(ofCredential(principal, uuid));
    }

    public Ticket cancel(CertVaultPrincipal principal, String uuid) {
        CliRequest r = ofCredential(principal, uuid);
        cliRequestMapper.update(null, new UpdateWrapper<CliRequest>().eq("id", r.getId())
                .in("status", PENDING, APPROVED).gt("expires_at", now()).set("status", CANCELLED));
        messages.settle(uuid, MessageKind.CLI_REQUEST);
        return ticket(cliRequestMapper.selectById(r.getId()));
    }

    /**
     * Hand the approved keys out, once
     */
    public List<SealedKey> collect(CertVaultPrincipal principal, String uuid) throws Exception {
        CliRequest r = ofCredential(principal, uuid);
        String status = status(r);
        if ( !APPROVED.equals(status) ) {
            throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(), switch ( status ) {
                case PENDING -> "The request has not been approved yet.";
                case COLLECTED -> "The private keys of this request have already been collected.";
                case EXPIRED -> "The request has expired.";
                default -> "The request was " + status.toLowerCase() + ".";
            });
        }
        byte[] publicKey = PrivkeySealer.publicKey(r.getPublicKey());
        List<SealedKey> keys = new ArrayList<>();
        for ( String cert : certUuids(r) ) {
            // Checks again that the user may still export it
            byte[] pem = Base64.getMimeDecoder().decode(
                    certificateService.getCertificatePrivkeyOf(cert, principal.username()));
            PrivkeySealer.Sealed sealed = PrivkeySealer.seal(publicKey, r.getUuid(), cert, pem);
            keys.add(new SealedKey(cert, sealed.enc(), sealed.ciphertext()));
        }
        transactionTemplate.executeWithoutResult(tx -> {
            LocalDateTime now = now();
            // Only one call gets the keys, even across replicas
            if ( cliRequestMapper.update(null, new UpdateWrapper<CliRequest>().eq("id", r.getId())
                    .eq("status", APPROVED).gt("expires_at", now)
                    .set("status", COLLECTED).set("collected_at", now)) != 1 ) {
                throw gone();
            }
            events(r, AuditAction.SSL_PRIVKEY_EXPORT).forEach(e -> auditRecorder.recordRequired(
                    e.detail("via", "cli-request").detail("host", r.getHostName())));
        });
        return keys;
    }

    // ---- web UI ----

    public PageDTO<View> list(String username, boolean open, int page, int limit) {
        LocalDateTime now = now();
        QueryWrapper<CliRequest> q = new QueryWrapper<CliRequest>().eq("uid", user(username).getId());
        if ( open ) {
            q.eq("status", PENDING).gt("expires_at", now);
        } else {
            q.gt("created_at", now.minusDays(KEEP_DAYS))
                    .and(w -> w.ne("status", PENDING).or().le("expires_at", now));
        }
        Page<CliRequest> result = cliRequestMapper.selectPage(
                new Page<>(Math.max(1, page), Math.clamp(limit, 1, 100)), q.orderByDesc("created_at", "id"));
        return new PageDTO<>(result.getTotal(), views(result.getRecords()));
    }

    public long count(String username) {
        return cliRequestMapper.selectCount(new QueryWrapper<CliRequest>().eq("uid", user(username).getId())
                .eq("status", PENDING).gt("expires_at", now()));
    }

    /** Requests of a user by UUID, those that do not exist left out */
    public Map<String, View> byUuid(Integer uid, Collection<String> uuids) {
        return uuids.isEmpty() ? Map.of() : views(cliRequestMapper.selectList(new QueryWrapper<CliRequest>()
                .eq("uid", uid).in("uuid", uuids))).stream().collect(Collectors.toMap(View::uuid, Function.identity()));
    }

    public View get(String username, String uuid) {
        return views(List.of(ofUser(user(username), uuid))).getFirst();
    }

    /**
     * Approve (needs the password or a passkey) or reject a request of the user
     */
    public View decide(String username, String uuid, boolean approve, IdentityProof proof) {
        User user = user(username);
        CliRequest r = ofUser(user, uuid);
        requirePending(r);
        AuditAction action = approve ? AuditAction.SSL_PRIVKEY_APPROVE : AuditAction.SSL_PRIVKEY_REJECT;
        if ( approve ) {
            try {
                identityVerifier.verify(user, proof);
            } catch ( LoginException e ) {
                events(r, action).forEach(x -> auditRecorder.record(
                        x.failed(ResultStatusCodeConstant.FORBIDDEN.getResultCode(), e.getMessage())));
                throw e;
            }
        }
        transactionTemplate.executeWithoutResult(tx -> {
            LocalDateTime now = now();
            UpdateWrapper<CliRequest> update = new UpdateWrapper<CliRequest>().eq("id", r.getId())
                    .eq("status", PENDING).gt("expires_at", now)
                    .set("status", approve ? APPROVED : REJECTED).set("decided_at", now);
            if ( approve ) {
                update.set("expires_at", now.plus(TTL));
            }
            if ( cliRequestMapper.update(null, update) != 1 ) {
                throw gone();
            }
            messages.settle(uuid, MessageKind.CLI_REQUEST);
            events(r, action).forEach(e -> auditRecorder.recordRequired(e.detail("host", r.getHostName())
                    .detail("confirm", approve ? proof.usesPasskey() ? "passkey" : "password" : null)));
        });
        return get(username, uuid);
    }

    @Scheduled(cron = "0 25 * * * *")
    public void cleanup() {
        schedulerLock.runExclusively("cli-request-cleanup", Duration.ofMinutes(30), () -> {
            LocalDateTime cutoff = now().minusDays(KEEP_DAYS);
            int n = cliRequestMapper.delete(new QueryWrapper<CliRequest>().lt("created_at", cutoff));
            messages.deleteBefore(MessageKind.CLI_REQUEST, cutoff);
            if ( n > 0 ) {
                log.info("Deleted {} old CLI requests", n);
            }
        });
    }

    // ---- helpers ----

    private static String credential(CertVaultPrincipal principal) {
        String credential = principal.credentialId();
        if ( credential == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(),
                    "Only the CertVault CLI and API tokens can ask for an approval.");
        }
        return credential;
    }

    private CliRequest ofCredential(CertVaultPrincipal principal, String uuid) {
        CliRequest r = cliRequestMapper.selectOne(new QueryWrapper<CliRequest>().eq("uuid", uuid)
                .eq("uid", principal.uid()).eq("credential", credential(principal)), false);
        if ( r == null ) {
            throw missing();
        }
        return r;
    }

    private CliRequest ofUser(User user, String uuid) {
        CliRequest r = cliRequestMapper.selectOne(new QueryWrapper<CliRequest>().eq("uuid", uuid)
                .eq("uid", user.getId()), false);
        if ( r == null ) {
            throw missing();
        }
        return r;
    }

    private static void requirePending(CliRequest r) {
        if ( !PENDING.equals(status(r)) ) {
            throw gone();
        }
    }

    private static String status(CliRequest r) {
        boolean open = PENDING.equals(r.getStatus()) || APPROVED.equals(r.getStatus());
        return open && !r.getExpiresAt().isAfter(LocalDateTime.now()) ? EXPIRED : r.getStatus();
    }

    private Ticket ticket(CliRequest r) {
        String base = pkiProperties.getServerBaseUrl();
        return new Ticket(r.getUuid(), status(r), code(r),
                (base == null ? "" : base.replaceAll("/+$", "")) + PAGE + r.getUuid(), r.getExpiresAt());
    }

    private static String code(CliRequest r) {
        return PrivkeySealer.code(PrivkeySealer.publicKey(r.getPublicKey()), r.getUuid());
    }

    private List<View> views(List<CliRequest> requests) {
        List<String> uuids = requests.stream().flatMap(r -> certUuids(r).stream()).distinct().toList();
        Map<String, Certificate> certs = uuids.isEmpty() ? Map.of()
                : certificateMapper.selectList(new QueryWrapper<Certificate>()
                        .select("uuid", "comment", "algorithm", "key_size", "not_after").in("uuid", uuids)).stream()
                .collect(Collectors.toMap(Certificate::getUuid, Function.identity(), (a, b) -> a));
        return requests.stream().map(r -> new View(r.getUuid(), status(r), code(r),
                certUuids(r).stream().map(u -> {
                    Certificate c = certs.get(u);
                    return c == null ? new Cert(u, null, null, null, null)
                            : new Cert(u, c.getComment(), c.getAlgorithm(), c.getKeySize(), c.getNotAfter());
                }).toList(), r.getHostName(), r.getClientVersion(), r.getRequestIp(), r.getSignIn(),
                r.getSignInName(), r.getCreatedAt(), r.getExpiresAt(), r.getDecidedAt(), r.getCollectedAt())).toList();
    }

    /** One audit entry per certificate, so the history of each is complete */
    private List<AuditEvent> events(CliRequest r, AuditAction action) {
        return certUuids(r).stream().map(cert -> AuditEvent.of(action)
                .target(auditTargets.resolve(AuditTargetType.SSL, cert)).detail("request", r.getUuid())).toList();
    }

    private static List<String> certUuids(CliRequest r) {
        return Arrays.asList(r.getCertUuids().split(","));
    }

    private User user(String username) {
        User user = userMapper.selectOne(new QueryWrapper<User>().eq("username", username).eq("deleted", false));
        if ( user == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The user does not exist.");
        }
        return user;
    }

    /** Text from the client is shown to the user: no control or text direction characters */
    private static String clean(String value, int max) {
        if ( value == null ) {
            return null;
        }
        String s = value.replaceAll("[\\p{C}\\p{Zl}\\p{Zp}]", "").strip();
        return s.isEmpty() ? null : s.length() > max ? s.substring(0, max) : s;
    }

    private static LocalDateTime now() {
        return LocalDateTime.now().truncatedTo(ChronoUnit.MILLIS);
    }

    private static ParamValidateException invalid(String message) {
        return new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), message);
    }

    private static ParamValidateException missing() {
        return new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The request does not exist.");
    }

    private static ParamValidateException gone() {
        return invalid("The request has already been answered or has expired.");
    }
}
