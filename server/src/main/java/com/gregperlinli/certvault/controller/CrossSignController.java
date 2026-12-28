package com.gregperlinli.certvault.controller;

import com.gregperlinli.certvault.audit.AuditAction;
import com.gregperlinli.certvault.audit.AuditTargetType;
import com.gregperlinli.certvault.audit.Audited;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.dto.PageDTO;
import com.gregperlinli.certvault.service.CrossSignService;
import com.gregperlinli.certvault.service.CrossSignService.*;
import com.gregperlinli.certvault.security.IdentityProof;
import com.gregperlinli.certvault.security.SecurityUtils;
import com.gregperlinli.certvault.domain.vo.ResultVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

/**
 * Cross-signing of CAs, and the certificates of a CA
 *
 * @author gregPerlinLi
 * @since 2026-12-24
 */
@Tag(name = "Cross-signing", description = "Let devices trusting one root accept certificates of another CA")
@PreAuthorize("hasAnyRole('ADMIN', 'SUPERADMIN')")
@RequestMapping("/api/v1/admin/cert")
@RestController
public class CrossSignController {

    @Resource
    CrossSignService service;

    public record SignBody(String subjectUuid, String issuerUuid, Integer expiry, Boolean renewal, String password,
                           String note, JsonNode passkey) {
        Spec spec() {
            return new Spec(subjectUuid, issuerUuid, expiry, renewal);
        }
    }

    public record DecisionBody(boolean approve, String note) {
    }

    public record SignApprovedBody(String password, JsonNode passkey) {
    }

    public record PublishBody(boolean published) {
    }

    public record RevokeBody(Integer reason) {
    }

    @Operation(summary = "List CAs for Cross-signing", description = "Usable CAs of every admin: those of others need their approval")
    @GetMapping("/cross/candidate")
    public ResultVO<PageDTO<CaRef>> candidates(@RequestParam(value = "keyword", required = false) String keyword,
                                               @RequestParam(value = "page", defaultValue = "1") Integer page,
                                               @RequestParam(value = "limit", defaultValue = "10") Integer limit) {
        return ok(service.candidates(SecurityUtils.currentUsername(), keyword, page, limit));
    }

    @Operation(summary = "List Cross-signings", description = "Published cross certificates involving a CA of the current "
            + "user, those expired within 30 days included; superadmins see all")
    @GetMapping("/cross")
    public ResultVO<java.util.List<Link>> links() {
        return ok(service.links(SecurityUtils.currentUsername()));
    }

    @Operation(summary = "Preview Cross-signing", description = "Checks whether the issuer can sign the subject, without signing")
    @PostMapping("/cross/preview")
    public ResultVO<Preview> preview(@RequestBody SignBody body) throws Exception {
        return ok(service.preview(SecurityUtils.currentUsername(), body.spec()));
    }

    @Operation(summary = "Cross-sign a CA", description = "The issuer signs the name and key of the subject. For the owner "
            + "of both CAs and superadmins; needs the account password or a passkey.")
    @Audited(value = AuditAction.CA_CROSS_SIGN, type = AuditTargetType.CA, target = "#body.subjectUuid",
            detail = {"issuer=#body.issuerUuid", "serial=#result.data.serial", "notAfter=#result.data.notAfter",
                    "confirm=T(com.gregperlinli.certvault.security.IdentityProof).method(#body.passkey)"}, required = true)
    @PostMapping("/cross")
    public ResultVO<CertInfo> sign(@RequestBody SignBody body) throws Exception {
        return ok(service.sign(SecurityUtils.currentUsername(), body.spec(),
                new IdentityProof(body.password(), body.passkey())));
    }

    @Operation(summary = "List Cross-signing Requests", description = "Own requests and those to answer; superadmins see all")
    @GetMapping("/cross/request")
    public ResultVO<PageDTO<Request>> requests(@RequestParam(value = "open", defaultValue = "false") boolean open,
                                               @RequestParam(value = "page", defaultValue = "1") Integer page,
                                               @RequestParam(value = "limit", defaultValue = "10") Integer limit) {
        return ok(service.requests(SecurityUtils.currentUsername(), open, page, limit));
    }

    @Operation(summary = "Count Waiting Requests", description = "Requests to answer, and approved ones to sign")
    @GetMapping("/cross/request/count")
    public ResultVO<Long> waiting() {
        return ok(service.waiting(SecurityUtils.currentUsername()));
    }

    @Operation(summary = "Request Cross-signing", description = "Ask the owner of the CA that is not yours")
    @Audited(value = AuditAction.CA_CROSS_REQUEST, type = AuditTargetType.CA, target = "#body.subjectUuid",
            detail = {"issuer=#body.issuerUuid", "days=#body.expiry"})
    @PostMapping("/cross/request")
    public ResultVO<Request> request(@RequestBody SignBody body) throws Exception {
        return ok(service.request(SecurityUtils.currentUsername(), body.spec(), body.note()));
    }

    @Operation(summary = "Answer Cross-signing Request", description = "For the owner of the other CA and superadmins. "
            + "Rejecting also withdraws an approval that was not used yet.")
    @Audited(value = AuditAction.CA_CROSS_APPROVE, action = "#body.approve ? 'CA_CROSS_APPROVE' : 'CA_CROSS_REJECT'",
            type = AuditTargetType.CA, targetAfter = "#result.data.subject.uuid",
            detail = {"request=#uuid", "issuer=#result.data.issuer.uuid", "user=#result.data.requestedBy"})
    @PostMapping("/cross/request/{uuid}/decision")
    public ResultVO<Request> decide(@PathVariable("uuid") String uuid, @RequestBody DecisionBody body) throws Exception {
        return ok(service.decide(SecurityUtils.currentUsername(), uuid, body.approve(), body.note()));
    }

    @Operation(summary = "Sign Approved Request", description = "Signs exactly what was approved, once. For the requester; "
            + "needs the account password or a passkey.")
    @Audited(value = AuditAction.CA_CROSS_SIGN, type = AuditTargetType.CA, targetAfter = "#result.data.caUuid",
            detail = {"request=#uuid", "issuer=#result.data.issuerUuid", "serial=#result.data.serial",
                    "notAfter=#result.data.notAfter",
                    "confirm=T(com.gregperlinli.certvault.security.IdentityProof).method(#body.passkey)"}, required = true)
    @PostMapping("/cross/request/{uuid}/sign")
    public ResultVO<CertInfo> signApproved(@PathVariable("uuid") String uuid, @RequestBody SignApprovedBody body) throws Exception {
        return ok(service.signApproved(SecurityUtils.currentUsername(), uuid,
                new IdentityProof(body.password(), body.passkey())));
    }

    @Operation(summary = "Cancel Cross-signing Request")
    @Audited(value = AuditAction.CA_CROSS_CANCEL, type = AuditTargetType.CA, targetAfter = "#result.data.subject.uuid",
            detail = "request=#uuid")
    @DeleteMapping("/cross/request/{uuid}")
    public ResultVO<Request> cancel(@PathVariable("uuid") String uuid) {
        return ok(service.cancel(SecurityUtils.currentUsername(), uuid));
    }

    @Operation(summary = "List Certificates of a CA", description = "Its own, earlier versions, cross certificates it got "
            + "and those it signed for other CAs")
    @GetMapping("/ca/{uuid}/certificates")
    public ResultVO<Certificates> certificates(@PathVariable("uuid") String uuid) {
        return ok(service.certificates(SecurityUtils.currentUsername(), uuid));
    }

    @Operation(summary = "Publish Cross Certificate", description = "Whether exported chains and the .p7c file use it")
    @Audited(value = AuditAction.CA_CERT_PUBLISH, type = AuditTargetType.CA, target = "#uuid",
            detail = {"serial=#result.data.serial", "published=#body.published"})
    @PatchMapping("/ca/{uuid}/certificates/{cert}")
    public ResultVO<CertInfo> publish(@PathVariable("uuid") String uuid, @PathVariable("cert") String cert,
                                      @RequestBody PublishBody body) {
        return ok(service.publish(SecurityUtils.currentUsername(), uuid, cert, body.published()));
    }

    @Operation(summary = "Revoke Cross Certificate", description = "Puts this certificate on the CRL of its issuer. The CA "
            + "keeps working for devices trusting its other roots. Reasons: 0, 3, 4, 5, 9.")
    @Audited(value = AuditAction.CA_CERT_REVOKE, type = AuditTargetType.CA, target = "#uuid",
            detail = {"serial=#result.data.serial", "issuer=#result.data.issuerUuid", "reason=#body.reason"})
    @PostMapping("/ca/{uuid}/certificates/{cert}/revoke")
    public ResultVO<CertInfo> revoke(@PathVariable("uuid") String uuid, @PathVariable("cert") String cert,
                                     @RequestBody RevokeBody body) {
        return ok(service.revoke(SecurityUtils.currentUsername(), uuid, cert, body.reason() == null ? 0 : body.reason()));
    }

    private static <T> ResultVO<T> ok(T data) {
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success", data);
    }
}
