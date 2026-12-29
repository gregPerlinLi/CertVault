package com.gregperlinli.certvault.mcp;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gregperlinli.certvault.audit.AuditAction;
import com.gregperlinli.certvault.audit.AuditEvent;
import com.gregperlinli.certvault.audit.AuditRecorder;
import com.gregperlinli.certvault.audit.AuditTargetType;
import com.gregperlinli.certvault.audit.AuditTargets;
import com.gregperlinli.certvault.certificate.CertAnalyzer;
import com.gregperlinli.certvault.certificate.CertConverter;
import com.gregperlinli.certvault.config.properties.McpProperties;
import com.gregperlinli.certvault.domain.dto.*;
import com.gregperlinli.certvault.domain.entities.Ca;
import com.gregperlinli.certvault.domain.entities.CertPrivkeyResult;
import com.gregperlinli.certvault.domain.entities.Revocation;
import com.gregperlinli.certvault.domain.entities.SubjectAltName;
import com.gregperlinli.certvault.security.CertVaultPrincipal;
import com.gregperlinli.certvault.security.TokenPermission;
import com.gregperlinli.certvault.service.PrivkeyTicketService;
import com.gregperlinli.certvault.service.RevocationService;
import com.gregperlinli.certvault.service.interfaces.ICaService;
import com.gregperlinli.certvault.service.interfaces.ICertificateService;
import com.gregperlinli.certvault.service.interfaces.IUserService;
import com.gregperlinli.certvault.utils.AuthUtils;
import com.gregperlinli.certvault.utils.CertUtils;
import jakarta.annotation.Resource;
import org.bouncycastle.asn1.x500.RDN;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x500.style.BCStyle;
import org.bouncycastle.asn1.x500.style.IETFUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.*;

import static com.gregperlinli.certvault.mcp.McpTool.Kind.*;

/**
 * The tools CertVault offers to AI clients.
 * <p>
 * Every tool works on behalf of the API token's owner, under the same ownership rules as the REST API, and
 * declares the token permission it needs. Private keys never leave through MCP: issuing returns a one-time
 * download link instead (with the ssl:privkey permission).
 *
 * @author gregPerlinLi
 * @since 2026-12-22
 */
@Component
public class CertVaultTools {

    private static final int PAGE_DEFAULT = 20;
    private static final int PAGE_MAX = 100;

    @Resource
    ICertificateService certificateService;
    @Resource
    ICaService caService;
    @Resource
    IUserService userService;
    @Resource
    RevocationService revocationService;
    @Resource
    PrivkeyTicketService privkeyTicketService;
    @Resource
    AuditRecorder auditRecorder;
    @Resource
    AuditTargets auditTargets;
    @Resource
    McpProperties mcpProperties;

    @Value("${spring.application.version:}")
    String version;

    private List<McpTool> tools;

    /**
     * @return all tools, in the order they are listed
     */
    public List<McpTool> all() {
        if ( tools == null ) {
            tools = List.of(whoami(), listSslCerts(), getSslCert(), listExpiringCerts(), listCas(), getCa(),
                    issueSslCert(), renewSslCert(), updateSslComment(), createPrivkeyLink(), inspectCert(),
                    convertCert());
        }
        return tools;
    }

    // ---- account ----

    private McpTool whoami() {
        return new McpTool("whoami", "Who am I",
                "The CertVault account and API token this connection acts as: username, role, scopes and the "
                        + "tools the token may use. Call it first when unsure what is allowed.",
                null, READ, Schema.object().strict(),
                Schema.object().string("username", "Username").string("displayName", "Display name")
                        .string("role", "USER, ADMIN or SUPERADMIN").array("scopes", "Token scopes", Schema.stringItems())
                        .array("permissions", "Fine-grained token permissions (empty: the scopes decide)", Schema.stringItems())
                        .string("server", "CertVault version").loose(),
                (p, a) -> {
                    UserProfileDTO profile = userService.getOwnProfile(p.username());
                    Map<String, Object> out = McpJson.obj()
                            .put("username", p.username())
                            .put("displayName", profile == null ? null : profile.getDisplayName())
                            .put("role", AuthUtils.roleIdToRoleName(p.role()))
                            .put("scopes", List.copyOf(p.scopes()))
                            .put("permissions", List.copyOf(p.permissions()))
                            .put("server", version)
                            .build();
                    return new McpTool.Result(out, "Signed in as " + p.username() + " ("
                            + AuthUtils.roleIdToRoleName(p.role()) + "), token scopes " + p.scopes()
                            + (p.permissions().isEmpty() ? "" : ", permissions " + p.permissions()) + ".");
                });
    }

    // ---- SSL certificates ----

    private static Schema certSummarySchema() {
        return Schema.object().string("uuid", "Certificate UUID").string("comment", "Name given by the owner")
                .string("caUuid", "Issuing CA").string("owner", "Owner username")
                .string("algorithm", "Key algorithm").integer("keySize", "Key size", null, null)
                .string("notBefore", "Valid from").string("notAfter", "Valid until")
                .string("status", "pending, active, expiring (within 30 days), expired or revoked")
                .integer("daysLeft", "Days until it expires (negative: expired)", null, null);
    }

    private static Map<String, Object> listOutput(Schema item) {
        return Schema.object().integer("total", "Matches in total", null, null)
                .integer("page", "Page", null, null).integer("limit", "Page size", null, null)
                .array("items", "This page", Schema.items(item)).loose();
    }

    private McpTool listSslCerts() {
        return new McpTool("list_ssl_certs", "List SSL certificates",
                "Search the SSL certificates the account can see (its own; admins also those of their CAs). Returns "
                        + "summaries; call get_ssl_cert for details and the PEM.",
                TokenPermission.SSL_READ, READ,
                Schema.object()
                        .string("keyword", "Matches the UUID, comment, CA UUID or owner")
                        .string("status", "Validity filter", List.of("pending", "active", "expiring", "expired"))
                        .string("algorithm", "Key algorithm", List.of("RSA", "EC", "Ed25519"))
                        .string("orderBy", "Sort field (default: newest first)", List.of("notAfter", "createdAt", "comment"))
                        .bool("ascending", "Sort ascending (default false)")
                        .integer("page", "Page, from 1", 1, null)
                        .integer("limit", "Page size (default 20, at most 100)", 1, PAGE_MAX).strict(),
                listOutput(certSummarySchema()),
                (p, a) -> {
                    int page = a.integer("page", 1, 1, Integer.MAX_VALUE);
                    int limit = a.integer("limit", PAGE_DEFAULT, 1, PAGE_MAX);
                    String orderBy = a.string("orderBy");
                    PageDTO<CertInfoDTO> r = certificateService.getCertificates(a.string("keyword"),
                            new CertFilter(a.string("status"), a.string("algorithm"), null, null), p.username(), page,
                            limit, orderBy == null ? false : a.bool("ascending", false),
                            orderBy == null ? "createdAt" : orderBy);
                    List<Map<String, Object>> items = r.getList() == null ? List.of()
                            : r.getList().stream().map(CertVaultTools::certSummary).toList();
                    return new McpTool.Result(page(r.getTotal(), page, limit, items),
                            r.getTotal() + " certificate(s) match" + (items.isEmpty() ? "." : "; showing "
                                    + items.size() + ": " + names(items) + "."));
                });
    }

    private McpTool getSslCert() {
        return new McpTool("get_ssl_cert", "Get an SSL certificate",
                "Details of one SSL certificate: subject, issuer, validity, SANs and other extensions, fingerprints, "
                        + "revocation status, and the PEM (with the chain when includeChain is true). Never includes "
                        + "the private key.",
                TokenPermission.SSL_READ, READ,
                Schema.object().string("uuid", "Certificate UUID")
                        .bool("includeChain", "Append the issuing CAs to the PEM (default true)")
                        .bool("includeRoot", "Include the root CA in the chain (default false)")
                        .required("uuid").strict(),
                certSummarySchema().obj("details", "Decoded X.509 certificate")
                        .string("pem", "PEM certificate (chain)").obj("revocation", "Revocation, when revoked").loose(),
                (p, a) -> {
                    String uuid = a.required("uuid");
                    CertInfoDTO info = findCert(p, uuid);
                    boolean chain = a.bool("includeChain", true);
                    String b64 = chain ? certificateService.getCertificateCertChain(uuid, p.username(), a.bool("includeRoot", false), null)
                            : certificateService.getCertificateCert(uuid, p.username());
                    String leaf = certificateService.getCertificateCert(uuid, p.username());
                    Map<String, Object> out = certSummary(info);
                    out.put("details", McpJson.slim(McpJson.plain(new CertificateDetailsDTO(CertAnalyzer.analyzeCertificate(leaf)))));
                    out.put("pem", pem(b64));
                    Revocation rev = revocationService.status(RevocationService.SSL, uuid);
                    if ( rev != null ) {
                        out.put("revocation", McpJson.obj().put("revokedAt", rev.getRevokedAt())
                                .put("reason", rev.getReason()).build());
                    }
                    return new McpTool.Result(out, "Certificate " + label(out) + ", " + out.get("status")
                            + ", valid until " + out.get("notAfter") + ".");
                });
    }

    private McpTool listExpiringCerts() {
        return new McpTool("list_expiring_certs", "List expiring SSL certificates",
                "SSL certificates that expire within the given number of days (and are not revoked), soonest first. "
                        + "Set includeExpired to also list those that already expired.",
                TokenPermission.SSL_READ, READ,
                Schema.object().integer("days", "Window in days (default 30)", 1, 3650)
                        .bool("includeExpired", "Also list expired certificates (default false)")
                        .integer("limit", "At most this many (default 50, at most 100)", 1, PAGE_MAX).strict(),
                listOutput(certSummarySchema()),
                (p, a) -> {
                    int days = a.integer("days", 30, 1, 3650);
                    int limit = a.integer("limit", 50, 1, PAGE_MAX);
                    boolean expired = a.bool("includeExpired", false);
                    LocalDateTime now = LocalDateTime.now();
                    LocalDateTime until = now.plusDays(days);
                    List<Map<String, Object>> items = new ArrayList<>();
                    // Sorted by expiry: stop at the first certificate beyond the window
                    int page = 1;
                    outer:
                    while ( true ) {
                        PageDTO<CertInfoDTO> r = certificateService.getCertificates(null, CertFilter.NONE, p.username(),
                                page, PAGE_MAX, true, "notAfter");
                        if ( r.getList() == null || r.getList().isEmpty() ) {
                            break;
                        }
                        for ( CertInfoDTO c : r.getList() ) {
                            if ( c.getNotAfter().isAfter(until) ) {
                                break outer;
                            }
                            if ( c.getRevokedAt() != null || (!expired && c.getNotAfter().isBefore(now)) ) {
                                continue;
                            }
                            items.add(certSummary(c));
                            if ( items.size() >= limit ) {
                                break outer;
                            }
                        }
                        if ( (long) page * PAGE_MAX >= r.getTotal() ) {
                            break;
                        }
                        page++;
                    }
                    return new McpTool.Result(page((long) items.size(), 1, limit, items), items.isEmpty()
                            ? "No certificate expires within " + days + " days."
                            : items.size() + " certificate(s) expire within " + days + " days: " + names(items) + ".");
                });
    }

    // ---- CAs ----

    private static Schema caSummarySchema() {
        return Schema.object().string("uuid", "CA UUID").string("comment", "Name given by the owner")
                .string("parentCa", "Parent CA UUID (empty for a root)").bool("allowSubCa", "May sign intermediate CAs")
                .bool("available", "Usable for issuing").string("algorithm", "Key algorithm")
                .integer("keySize", "Key size", null, null).string("owner", "Owner username")
                .string("notBefore", "Valid from").string("notAfter", "Valid until")
                .string("status", "pending, active, expiring, expired or revoked")
                .integer("daysLeft", "Days until it expires", null, null);
    }

    private McpTool listCas() {
        return new McpTool("list_cas", "List CAs",
                "The CAs this account may issue SSL certificates from (bound to it by an administrator). Use a CA's "
                        + "uuid as caUuid in issue_ssl_cert.",
                TokenPermission.CA_READ, READ,
                Schema.object().string("keyword", "Matches the UUID or comment")
                        .string("status", "Validity filter", List.of("pending", "active", "expiring", "expired"))
                        .integer("page", "Page, from 1", 1, null)
                        .integer("limit", "Page size (default 20, at most 100)", 1, PAGE_MAX).strict(),
                listOutput(caSummarySchema()),
                (p, a) -> {
                    int page = a.integer("page", 1, 1, Integer.MAX_VALUE);
                    int limit = a.integer("limit", PAGE_DEFAULT, 1, PAGE_MAX);
                    PageDTO<CaInfoDTO> r = caService.getBoundCas(a.string("keyword"),
                            new CertFilter(a.string("status"), null, null, null), p.username(), page, limit, true, null);
                    List<Map<String, Object>> items = r.getList() == null ? List.of()
                            : r.getList().stream().map(CertVaultTools::caSummary).toList();
                    return new McpTool.Result(page(r.getTotal(), page, limit, items), items.isEmpty()
                            ? "No CA is available to this account; an administrator has to bind one."
                            : r.getTotal() + " CA(s): " + names(items) + ".");
                });
    }

    private McpTool getCa() {
        return new McpTool("get_ca", "Get a CA",
                "Details of a CA available to this account, with its certificate (chain) as PEM, e.g. to install "
                        + "it as trusted.",
                TokenPermission.CA_READ, READ,
                Schema.object().string("uuid", "CA UUID")
                        .bool("includeChain", "PEM of the whole chain up to the root (default false)")
                        .required("uuid").strict(),
                caSummarySchema().obj("details", "Decoded X.509 certificate").string("pem", "PEM certificate")
                        .string("crlUrl", "Where its CRL is published").loose(),
                (p, a) -> {
                    String uuid = a.required("uuid");
                    CaInfoDTO info = findCa(p, uuid);
                    String b64 = a.bool("includeChain", false) ? caService.getCaCertChain(uuid, p.username(), true, null)
                            : caService.getCaCert(uuid, p.username());
                    String leaf = caService.getCaCert(uuid, p.username());
                    Map<String, Object> out = caSummary(info);
                    out.put("details", McpJson.slim(McpJson.plain(new CertificateDetailsDTO(CertAnalyzer.analyzeCertificate(leaf)))));
                    out.put("pem", pem(b64));
                    out.put("crlUrl", "/pki/crl/" + uuid + ".crl");
                    return new McpTool.Result(out, "CA " + label(out) + ", " + out.get("status") + ", valid until "
                            + out.get("notAfter") + ".");
                });
    }

    // ---- changes ----

    private static final String CLI_EXPORT = "run `cvcli cert export <uuid> --out <directory>`, the user approves it "
            + "in the web UI and the key is written to a file. Never read or print that file. " + McpServerConfig.CLI_INSTALL;

    private Map<String, Object> issuedOutput() {
        return certSummarySchema().string("pem", "PEM certificate with its chain")
                .obj("privateKey", "How to get the private key: a one-time download link, or where to export it",
                        Schema.object().string("url", "One-time download page, for the user to open while signed in")
                                .string("expiresAt", "The link expires at").string("note", "Explanation"))
                .loose();
    }

    private McpTool issueSslCert() {
        return new McpTool("issue_ssl_cert", "Issue an SSL certificate",
                "Issue a new SSL certificate from a CA available to this account (see list_cas). The key algorithm "
                        + "follows the CA. Subject fields not given are copied from the CA. Returns the certificate; "
                        + "the private key is never returned, only a one-time download link for the user when the "
                        + "token has the ssl:privkey permission.",
                TokenPermission.SSL_ISSUE, ISSUE,
                Schema.object()
                        .string("caUuid", "Issuing CA (from list_cas)")
                        .string("commonName", "Common name, usually the main host name")
                        .array("subjectAltNames", "Subject alternative names; the common name is not added automatically",
                                Schema.items(Schema.object().string("type", "Name type",
                                                List.of("DNS_NAME", "IP_ADDRESS", "URI", "EMAIL"))
                                        .string("value", "Host name, IP address, URI or email")))
                        .integer("expiry", "Validity in days (not beyond the CA)", 1, 3650)
                        .integer("keySize", "RSA: 2048, 3072, 4096; EC: 256, 384, 521 (default: 2048 or 256)", 256, 8192)
                        .string("comment", "Name shown in CertVault (default: the common name)")
                        .string("country", "C (default: the CA's)").string("province", "ST (default: the CA's)")
                        .string("city", "L (default: the CA's)").string("organization", "O (default: the CA's)")
                        .string("organizationalUnit", "OU (default: the CA's)")
                        .required("caUuid", "commonName", "expiry").strict(),
                issuedOutput(),
                (p, a) -> issue(p, a));
    }

    private McpTool.Result issue(CertVaultPrincipal p, Args a) throws Exception {
        String caUuid = a.required("caUuid");
        CaInfoDTO ca = findCa(p, caUuid);
        X500Name caSubject = CertUtils.parseCertificate(caService.getCaCert(caUuid, p.username())).getSubject();
        RequestCertDTO req = new RequestCertDTO();
        req.setCaUuid(caUuid);
        req.setCommonName(name(a.required("commonName"), "commonName"));
        req.setExpiry(a.integer("expiry", 0, 1, 3650));
        req.setAlgorithm(ca.getAlgorithm());
        Integer keySize = a.integer("keySize");
        req.setKeySize(keySize != null ? keySize : "RSA".equals(ca.getAlgorithm()) ? 2048 : 256);
        if ( "RSA".equals(ca.getAlgorithm()) && !List.of(2048, 3072, 4096).contains(req.getKeySize()) ) {
            throw new McpToolException("RSA keys must be 2048, 3072 or 4096 bits.");
        }
        req.setCountry(subject(a, "country", caSubject, BCStyle.C));
        req.setProvince(subject(a, "province", caSubject, BCStyle.ST));
        req.setCity(subject(a, "city", caSubject, BCStyle.L));
        req.setOrganization(subject(a, "organization", caSubject, BCStyle.O));
        req.setOrganizationalUnit(subject(a, "organizationalUnit", caSubject, BCStyle.OU));
        req.setComment(Optional.ofNullable(a.string("comment")).orElse(req.getCommonName()));
        List<SubjectAltName> sans = new ArrayList<>();
        for ( Map<String, Object> s : a.objects("subjectAltNames") ) {
            Args san = new Args(s);
            SubjectAltName.Type type;
            try {
                type = SubjectAltName.Type.valueOf(san.required("type"));
            } catch ( IllegalArgumentException e ) {
                throw new McpToolException("Unknown subject alternative name type: " + s.get("type"));
            }
            SubjectAltName name = SubjectAltName.of(type, san.required("value"));
            try {
                name.validate();
            } catch ( IllegalArgumentException e ) {
                throw new McpToolException(e.getMessage() + ": " + name.getValue());
            }
            sans.add(name);
        }
        req.setSubjectAltNames(sans);

        ResponseCertDTO r;
        AuditEvent event = AuditEvent.of(AuditAction.SSL_ISSUE)
                .detail("ca", caUuid).detail("commonName", req.getCommonName()).detail("algorithm", req.getAlgorithm())
                .detail("keySize", req.getKeySize()).detail("expiry", req.getExpiry());
        try {
            r = certificateService.requestCert(req, p.username());
        } catch ( Exception e ) {
            auditRecorder.record(event.failed(code(e), e.getMessage()).target(AuditTargetType.SSL, null, null));
            throw e;
        }
        if ( r == null ) {
            auditRecorder.record(event.failed(444, "Failed").target(AuditTargetType.SSL, null, null));
            throw new McpToolException("The certificate could not be issued.");
        }
        auditRecorder.record(event.target(auditTargets.resolve(AuditTargetType.SSL, r.getUuid())));
        return issued(p, r.getUuid(), "Issued");
    }

    private McpTool renewSslCert() {
        return new McpTool("renew_ssl_cert", "Renew an SSL certificate",
                "Renew an SSL certificate: a new certificate with the same key and names, valid for the given "
                        + "number of days from now. The certificate keeps its UUID. Optionally revoke the replaced "
                        + "version (reason superseded).",
                TokenPermission.SSL_RENEW, REPLACE,
                Schema.object().string("uuid", "Certificate UUID")
                        .integer("expiry", "New validity in days (not beyond the CA)", 1, 3650)
                        .bool("revokeOld", "Revoke the replaced version (default false)")
                        .required("uuid", "expiry").strict(),
                issuedOutput(),
                (p, a) -> {
                    String uuid = a.required("uuid");
                    int expiry = a.integer("expiry", 0, 1, 3650);
                    boolean revokeOld = a.bool("revokeOld", false);
                    AuditEvent event = AuditEvent.of(AuditAction.SSL_RENEW)
                            .target(auditTargets.resolve(AuditTargetType.SSL, uuid))
                            .detail("renewedFrom", uuid).detail("expiry", expiry).detail("revokeOld", revokeOld);
                    ResponseCertDTO r;
                    try {
                        r = certificateService.renewCert(uuid, expiry, p.username(), revokeOld);
                    } catch ( Exception e ) {
                        auditRecorder.record(event.failed(code(e), e.getMessage()));
                        throw e;
                    }
                    if ( r == null ) {
                        auditRecorder.record(event.failed(444, "Failed"));
                        throw new McpToolException("The certificate could not be renewed.");
                    }
                    auditRecorder.record(event);
                    return issued(p, r.getUuid(), "Renewed");
                });
    }

    private McpTool.Result issued(CertVaultPrincipal p, String uuid, String verb) throws Exception {
        Map<String, Object> out = certSummary(findCert(p, uuid));
        out.put("pem", pem(certificateService.getCertificateCertChain(uuid, p.username(), false, null)));
        String keyText;
        if ( p.allows(TokenPermission.SSL_PRIVKEY) ) {
            PrivkeyTicketService.Link link = privkeyLink(p, uuid);
            out.put("privateKey", McpJson.obj().put("url", link.url()).put("expiresAt", link.expiresAt())
                    .put("note", "Give this link to the user: it opens CertVault, where they download the key once, "
                            + "signed in. Do not try to fetch it yourself. With the CertVault CLI: " + CLI_EXPORT).build());
            keyText = " Private key: the user can download it once at " + link.url() + " (until "
                    + McpJson.plain(link.expiresAt()) + ").";
        } else {
            out.put("privateKey", McpJson.obj().put("note", "The private key is not available through this token. "
                    + "The user can export it in the CertVault web UI (SSL certificates, Export), or with the "
                            + "CertVault CLI: " + CLI_EXPORT).build());
            keyText = " The private key can be exported in the CertVault web UI.";
        }
        return new McpTool.Result(out, verb + " certificate " + label(out) + ", valid until " + out.get("notAfter")
                + "." + keyText);
    }

    private McpTool updateSslComment() {
        return new McpTool("update_ssl_comment", "Rename an SSL certificate",
                "Change the comment (the name shown in CertVault) of an SSL certificate.",
                TokenPermission.SSL_COMMENT, WRITE,
                Schema.object().string("uuid", "Certificate UUID").string("comment", "New comment (at most 500 characters)")
                        .required("uuid", "comment").strict(),
                certSummarySchema().loose(),
                (p, a) -> {
                    String uuid = a.required("uuid");
                    String comment = a.required("comment");
                    if ( comment.length() > 500 ) {
                        throw new McpToolException("The comment is longer than 500 characters.");
                    }
                    AuditEvent event = AuditEvent.of(AuditAction.SSL_COMMENT)
                            .target(auditTargets.resolve(AuditTargetType.SSL, uuid));
                    String from = event.getTargetName();
                    event.detail("from", from).detail("to", comment);
                    boolean ok;
                    try {
                        ok = certificateService.updateCertComment(uuid, comment, p.username());
                    } catch ( Exception e ) {
                        auditRecorder.record(event.failed(code(e), e.getMessage()));
                        throw e;
                    }
                    auditRecorder.record(ok ? event : event.failed(444, "Failed"));
                    if ( !ok ) {
                        throw new McpToolException("The comment could not be changed.");
                    }
                    Map<String, Object> out = certSummary(findCert(p, uuid));
                    return new McpTool.Result(out, "Renamed certificate " + uuid + " to \"" + comment + "\".");
                });
    }

    private McpTool createPrivkeyLink() {
        return new McpTool("create_privkey_link", "Private key download link",
                "Create a one-time link for the user to download the private key of an SSL certificate in the "
                        + "CertVault web UI. The key itself is never sent through MCP. To put the key on a machine "
                        + "you can run commands on, prefer the CertVault CLI: " + CLI_EXPORT + " The link works once, for the "
                        + "token's owner only, signed in, and expires after " + mcpProperties.getPrivkeyLinkTtl().toMinutes()
                        + " minutes.",
                TokenPermission.SSL_PRIVKEY, WRITE,
                Schema.object().string("uuid", "Certificate UUID").required("uuid").strict(),
                Schema.object().string("uuid", "Certificate UUID").string("url", "One-time download page")
                        .string("expiresAt", "The link expires at").loose(),
                (p, a) -> {
                    String uuid = a.required("uuid");
                    PrivkeyTicketService.Link link = privkeyLink(p, uuid);
                    Map<String, Object> out = McpJson.obj().put("uuid", uuid).put("url", link.url())
                            .put("expiresAt", link.expiresAt()).build();
                    return new McpTool.Result(out, "Give the user this one-time link to download the private key "
                            + "(signed in, until " + out.get("expiresAt") + "): " + link.url());
                });
    }

    private PrivkeyTicketService.Link privkeyLink(CertVaultPrincipal p, String uuid) {
        AuditEvent event = AuditEvent.of(AuditAction.SSL_PRIVKEY_LINK)
                .target(auditTargets.resolve(AuditTargetType.SSL, uuid));
        PrivkeyTicketService.Link link;
        try {
            link = privkeyTicketService.create(p.username(), uuid, p.apiTokenUuid());
        } catch ( RuntimeException e ) {
            auditRecorder.record(event.failed(code(e), e.getMessage()));
            throw e;
        }
        auditRecorder.recordRequired(event.detail("expiresAt", link.expiresAt().toString()));
        return link;
    }

    // ---- tools ----

    private McpTool inspectCert() {
        return new McpTool("inspect_cert", "Inspect a certificate",
                "Decode a PEM or Base64 DER certificate, certificate chain, private key or PKCS#12 (PFX) file and "
                        + "explain it: subject, issuer, validity, SANs, extensions, chain order and signatures, and "
                        + "which CertVault CA issued it. Paste PEM text in pem, or Base64 in base64 (DER or PFX). "
                        + "Private key values are never returned, only their type, size and fingerprints.",
                TokenPermission.TOOLS, READ,
                Schema.object().string("pem", "PEM text (certificates and/or a private key)")
                        .string("base64", "Base64 of a DER certificate or a PFX file")
                        .string("password", "Password of a PFX file").strict(),
                Schema.object().string("type", "CERTIFICATE, CHAIN, PRIVATE_KEY or PKCS12")
                        .obj("certificate", "Decoded certificate").obj("chain", "Ordered chain, leaf first")
                        .obj("privateKey", "Private key summary").obj("pkcs12", "PFX content").loose(),
                (p, a) -> {
                    String pem = a.string("pem");
                    String b64 = a.string("base64");
                    if ( (pem == null) == (b64 == null) ) {
                        throw new McpToolException("Give exactly one of pem or base64.");
                    }
                    String input = pem != null
                            ? Base64.getEncoder().encodeToString(pem.getBytes(StandardCharsets.UTF_8)) : b64;
                    InspectResultDTO r = CertAnalyzer.inspect(input, a.string("password"),
                            caService.platformCaLookup(p.username()));
                    // No private key material reaches the model
                    @SuppressWarnings("unchecked")
                    Map<String, Object> out = (Map<String, Object>) McpJson.slim(McpJson.plain(r));
                    return new McpTool.Result(out, "Detected " + r.getType() + ".");
                });
    }

    private McpTool convertCert() {
        return new McpTool("convert_cert", "Convert a certificate",
                "Convert a certificate between PEM and DER. Give PEM text to get Base64 DER, or Base64 DER to get "
                        + "PEM. Private keys are not accepted: convert those locally, e.g. with openssl.",
                TokenPermission.TOOLS, READ,
                Schema.object().string("pem", "PEM certificate, converted to DER")
                        .string("der", "Base64 of a DER certificate, converted to PEM").strict(),
                Schema.object().string("pem", "PEM certificate").string("der", "Base64 DER certificate").loose(),
                (p, a) -> {
                    String pem = a.string("pem");
                    String der = a.string("der");
                    if ( (pem == null) == (der == null) ) {
                        throw new McpToolException("Give exactly one of pem or der.");
                    }
                    if ( (pem != null && pem.contains("PRIVATE KEY")) ) {
                        throw new McpToolException("Private keys are not converted through MCP.");
                    }
                    if ( pem != null ) {
                        CertPrivkeyResult r = CertConverter.convertFromPemToDer(
                                Base64.getEncoder().encodeToString(pem.getBytes(StandardCharsets.UTF_8)), null);
                        return new McpTool.Result(McpJson.obj().put("der", r.getCertBase64()).build(),
                                "DER (Base64): " + r.getCertBase64());
                    }
                    CertPrivkeyResult r = CertConverter.convertFromDerToPem(der, null);
                    String out = pem(r.getCertBase64());
                    return new McpTool.Result(McpJson.obj().put("pem", out).build(), out);
                });
    }

    // ---- helpers ----

    private CertInfoDTO findCert(CertVaultPrincipal p, String uuid) {
        // Ownership is checked by the service, which throws when the certificate is not visible
        certificateService.getCertificateCert(uuid, p.username());
        PageDTO<CertInfoDTO> r = certificateService.getCertificates(uuid, CertFilter.NONE, p.username(), 1, 5, true, null);
        return Optional.ofNullable(r.getList()).orElse(List.of()).stream().filter(c -> uuid.equals(c.getUuid()))
                .findFirst().orElseThrow(() -> new McpToolException("The certificate does not exist."));
    }

    private CaInfoDTO findCa(CertVaultPrincipal p, String uuid) {
        caService.getCaCert(uuid, p.username());
        PageDTO<CaInfoDTO> r = caService.getBoundCas(uuid, CertFilter.NONE, p.username(), 1, 5, true, null);
        Optional<CaInfoDTO> found = Optional.ofNullable(r.getList()).orElse(List.of()).stream()
                .filter(c -> uuid.equals(c.getUuid())).findFirst();
        if ( found.isPresent() ) {
            return found.get();
        }
        // Own CAs of admins are not bound to them
        Ca ca = caService.getOne(new QueryWrapper<Ca>().eq("uuid", uuid).eq("deleted", false), false);
        if ( ca == null ) {
            throw new McpToolException("The CA does not exist.");
        }
        PageDTO<CaInfoDTO> own = caService.getCas(uuid, CertFilter.NONE, p.username(), 1, 5, true, null);
        return Optional.ofNullable(own.getList()).orElse(List.of()).stream().filter(c -> uuid.equals(c.getUuid()))
                .findFirst().orElseThrow(() -> new McpToolException("The CA is not available to this account."));
    }

    static Map<String, Object> certSummary(CertInfoDTO c) {
        return McpJson.obj().put("uuid", c.getUuid()).put("comment", c.getComment()).put("caUuid", c.getCaUuid())
                .put("owner", c.getOwner()).put("algorithm", c.getAlgorithm()).put("keySize", c.getKeySize())
                .put("notBefore", c.getNotBefore()).put("notAfter", c.getNotAfter())
                .put("status", status(c.getNotBefore(), c.getNotAfter(), c.getRevokedAt()))
                .put("daysLeft", daysLeft(c.getNotAfter())).build();
    }

    static Map<String, Object> caSummary(CaInfoDTO c) {
        return McpJson.obj().put("uuid", c.getUuid()).put("comment", c.getComment())
                .put("parentCa", c.getParentCa()).put("allowSubCa", c.getAllowSubCa()).put("available", c.getAvailable())
                .put("algorithm", c.getAlgorithm()).put("keySize", c.getKeySize()).put("owner", c.getOwner())
                .put("notBefore", c.getNotBefore()).put("notAfter", c.getNotAfter())
                .put("status", status(c.getNotBefore(), c.getNotAfter(), c.getRevokedAt()))
                .put("daysLeft", daysLeft(c.getNotAfter())).build();
    }

    static String status(LocalDateTime notBefore, LocalDateTime notAfter, LocalDateTime revokedAt) {
        LocalDateTime now = LocalDateTime.now();
        if ( revokedAt != null ) {
            return "revoked";
        }
        if ( notBefore != null && notBefore.isAfter(now) ) {
            return "pending";
        }
        if ( notAfter.isBefore(now) ) {
            return "expired";
        }
        return notAfter.isBefore(now.plusDays(com.gregperlinli.certvault.utils.QueryUtils.EXPIRING_DAYS))
                ? "expiring" : "active";
    }

    private static Integer daysLeft(LocalDateTime notAfter) {
        return notAfter == null ? null
                : (int) Math.floorDiv(java.time.Duration.between(LocalDateTime.now(), notAfter).toHours(), 24);
    }

    private static Map<String, Object> page(Long total, int page, int limit, List<Map<String, Object>> items) {
        return McpJson.obj().put("total", total == null ? 0 : total).put("page", page).put("limit", limit)
                .put("items", items).build();
    }

    private static String names(List<Map<String, Object>> items) {
        return String.join(", ", items.stream().limit(10).map(CertVaultTools::label).toList())
                + (items.size() > 10 ? ", …" : "");
    }

    private static String label(Map<String, Object> item) {
        Object comment = item.get("comment");
        Object uuid = item.get("uuid");
        String when = item.get("notAfter") == null ? "" : ", until " + item.get("notAfter").toString().substring(0, 10);
        return (comment == null || comment.toString().isBlank() ? uuid : "\"" + comment + "\" (" + uuid + ")") + when;
    }

    private static String pem(String base64) {
        return base64 == null ? null : new String(Base64.getMimeDecoder().decode(base64), StandardCharsets.UTF_8);
    }

    private static String subject(Args a, String arg, X500Name caSubject, org.bouncycastle.asn1.ASN1ObjectIdentifier oid) {
        String given = a.string(arg);
        if ( given != null ) {
            return name(given, arg);
        }
        RDN[] rdns = caSubject.getRDNs(oid);
        return rdns.length == 0 ? "" : IETFUtils.valueToString(rdns[0].getFirst().getValue());
    }

    /** A subject attribute value: the subject is assembled as a string, so no separators */
    private static String name(String value, String arg) {
        if ( value.length() > 64 || value.matches(".*[,+=\"\\\\<>#;\\p{Cntrl}].*") ) {
            throw new McpToolException("The argument " + arg + " must be at most 64 characters without , + = \" \\ < > # ;");
        }
        return value;
    }

    static Integer code(Throwable e) {
        try {
            Object code = e.getClass().getMethod("getCode").invoke(e);
            if ( code instanceof Integer i ) {
                return i;
            }
        } catch ( Exception ignored ) {
            // not a business exception
        }
        return 500;
    }
}
