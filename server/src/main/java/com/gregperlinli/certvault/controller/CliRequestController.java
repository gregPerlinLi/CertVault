package com.gregperlinli.certvault.controller;

import com.gregperlinli.certvault.annotation.DoesNotExistApiResponse;
import com.gregperlinli.certvault.annotation.NoValidSessionApiResponse;
import com.gregperlinli.certvault.annotation.PasswordValidationFailedApiResponse;
import com.gregperlinli.certvault.annotation.SuccessApiResponse;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.dto.PageDTO;
import com.gregperlinli.certvault.domain.vo.ResultVO;
import com.gregperlinli.certvault.security.IdentityProof;
import com.gregperlinli.certvault.security.SecurityUtils;
import com.gregperlinli.certvault.service.CliRequestService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

import java.util.List;

/**
 * Private key exports that the CLI asks for and the user approves in the web UI
 *
 * @author gregPerlinLi
 * @since 2026-12-28
 */
@Tag(name = "CLI Request", description = "Private key exports asked for by the CertVault CLI and approved in the web UI")
@NoValidSessionApiResponse
@RequestMapping("/api/v1/user")
@PreAuthorize("hasAnyRole('USER', 'ADMIN', 'SUPERADMIN')")
@RestController
public class CliRequestController {

    @Resource
    CliRequestService cliRequestService;

    // ---- CLI, with an API token or OAuth access token ----

    @Operation(summary = "Ask for Private Keys",
            description = "Ask the user to approve the export of the private keys of up to 20 SSL certificates in the "
                    + "web UI. `publicKey` is a one-time X25519 key; the keys are encrypted for it (HPKE, RFC 9180: "
                    + "X25519, HKDF-SHA256, ChaCha20-Poly1305). Needs the ssl:privkey permission. Show the user the "
                    + "returned `url` and `code`. The request expires after 10 minutes.")
    @SuccessApiResponse
    @DoesNotExistApiResponse
    @PostMapping("/cli/privkey-request")
    public ResultVO<CliRequestService.Ticket> create(@RequestBody CliRequestService.Create body,
                                                     HttpServletRequest request) {
        return ok(cliRequestService.create(SecurityUtils.currentPrincipal(), body, request.getRemoteAddr()));
    }

    @Operation(summary = "Get a Private Key Request", description = "Status of a request made with the same "
            + "credentials: PENDING, APPROVED, REJECTED, COLLECTED, CANCELLED or EXPIRED")
    @SuccessApiResponse
    @DoesNotExistApiResponse
    @GetMapping("/cli/privkey-request/{uuid}")
    public ResultVO<CliRequestService.Ticket> status(@Parameter(description = "Request UUID") @PathVariable("uuid") String uuid) {
        return ok(cliRequestService.status(SecurityUtils.currentPrincipal(), uuid));
    }

    @Operation(summary = "Collect Private Keys", description = "The encrypted private keys (PEM) of an approved "
            + "request, once and within 10 minutes of the approval. HPKE info is `certvault cli privkey v1`, the "
            + "additional data `<request UUID>/<certificate UUID>`.")
    @SuccessApiResponse
    @DoesNotExistApiResponse
    @PostMapping("/cli/privkey-request/{uuid}/collect")
    public ResultVO<List<CliRequestService.SealedKey>> collect(@Parameter(description = "Request UUID") @PathVariable("uuid") String uuid)
            throws Exception {
        return ok(cliRequestService.collect(SecurityUtils.currentPrincipal(), uuid));
    }

    @Operation(summary = "Cancel a Private Key Request", description = "Cancel a request made with the same credentials")
    @SuccessApiResponse
    @DoesNotExistApiResponse
    @DeleteMapping("/cli/privkey-request/{uuid}")
    public ResultVO<CliRequestService.Ticket> cancel(@Parameter(description = "Request UUID") @PathVariable("uuid") String uuid) {
        return ok(cliRequestService.cancel(SecurityUtils.currentPrincipal(), uuid));
    }

    // ---- web UI, only with an interactive login ----

    @Operation(summary = "List CLI Requests", description = "Requests of the current user: those waiting for an "
            + "answer, or the others of the last 30 days")
    @SuccessApiResponse
    @GetMapping("/cli-request")
    public ResultVO<PageDTO<CliRequestService.View>> list(
            @Parameter(description = "Only those waiting for an answer") @RequestParam(value = "open", defaultValue = "false") boolean open,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "limit", defaultValue = "10") int limit) {
        return ok(cliRequestService.list(SecurityUtils.currentUsername(), open, page, limit));
    }

    @Operation(summary = "Count CLI Requests", description = "Requests waiting for an answer of the current user")
    @SuccessApiResponse
    @GetMapping("/cli-request/count")
    public ResultVO<Long> count() {
        return ok(cliRequestService.count(SecurityUtils.currentUsername()));
    }

    @Operation(summary = "Get a CLI Request")
    @SuccessApiResponse
    @DoesNotExistApiResponse
    @GetMapping("/cli-request/{uuid}")
    public ResultVO<CliRequestService.View> get(@Parameter(description = "Request UUID") @PathVariable("uuid") String uuid) {
        return ok(cliRequestService.get(SecurityUtils.currentUsername(), uuid));
    }

    @Operation(summary = "Answer a CLI Request", description = "Approving (`approve: true`) needs the account "
            + "`password`, or the answer of a passkey as `passkey`. Only the user who is signed in to the CLI can answer.")
    @SuccessApiResponse
    @DoesNotExistApiResponse
    @PasswordValidationFailedApiResponse
    @PostMapping("/cli-request/{uuid}/decision")
    public ResultVO<CliRequestService.View> decide(@Parameter(description = "Request UUID") @PathVariable("uuid") String uuid,
                                                   @RequestBody JsonNode body) {
        return ok(cliRequestService.decide(SecurityUtils.currentUsername(), uuid,
                body.path("approve").asBoolean(false), IdentityProof.of(body)));
    }

    private static <T> ResultVO<T> ok(T data) {
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success", data);
    }
}
