package com.gregperlinli.certvault.controller;

import com.gregperlinli.certvault.annotation.NoValidSessionApiResponse;
import com.gregperlinli.certvault.annotation.SuccessApiResponse;
import com.gregperlinli.certvault.audit.AuditAction;
import com.gregperlinli.certvault.audit.AuditTargetType;
import com.gregperlinli.certvault.audit.Audited;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.dto.PasskeyDTO;
import com.gregperlinli.certvault.domain.entities.User;
import com.gregperlinli.certvault.domain.vo.ResultVO;
import com.gregperlinli.certvault.mapper.UserMapper;
import com.gregperlinli.certvault.security.IdentityProof;
import com.gregperlinli.certvault.security.IdentityVerifier;
import com.gregperlinli.certvault.security.PasskeyService;
import com.gregperlinli.certvault.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;

/**
 * Passkeys of the current user. Only for sign-in sessions, never for API tokens or OAuth applications.
 *
 * @author gregPerlinLi
 * @since 2026-12-25
 */
@Tag(name = "Passkey", description = "Passkeys (WebAuthn) of the current user")
@NoValidSessionApiResponse
@PreAuthorize("hasAnyRole('USER', 'ADMIN', 'SUPERADMIN')")
@RequestMapping("/api/v1/user/passkey")
@RestController
public class PasskeyController {

    @Resource
    PasskeyService passkeyService;

    @Resource
    IdentityVerifier identityVerifier;

    @Resource
    UserMapper userMapper;

    public record RegisterBody(String name, JsonNode credential) {
    }

    public record NameBody(String name) {
    }

    @Operation(summary = "List Passkeys")
    @SuccessApiResponse
    @GetMapping
    public ResultVO<List<PasskeyDTO>> list() {
        return ok(passkeyService.list(SecurityUtils.currentPrincipal().uid()));
    }

    @Operation(summary = "Start Adding a Passkey", description = "Options for navigator.credentials.create(). Needs the "
            + "account password or an existing passkey; accounts with neither need to have signed in within 10 minutes.")
    @SuccessApiResponse
    @PostMapping("/options")
    public ResultVO<Map<String, Object>> options(@RequestBody IdentityProof proof) {
        User user = user();
        identityVerifier.verifyForNewPasskey(user, proof);
        return ok(passkeyService.registrationOptions(user));
    }

    @Operation(summary = "Add a Passkey", description = "The browser's answer to the options, as RegistrationResponseJSON")
    @SuccessApiResponse
    @Audited(value = AuditAction.PASSKEY_ADD, type = AuditTargetType.USER, target = "#actor", detail = "name=#result.data?.name")
    @PostMapping
    public ResultVO<PasskeyDTO> register(@RequestBody RegisterBody body) {
        return ok(passkeyService.register(user(), body.credential(), body.name()));
    }

    @Operation(summary = "Rename a Passkey")
    @SuccessApiResponse
    @Audited(value = AuditAction.PASSKEY_RENAME, type = AuditTargetType.USER, target = "#actor", detail = "name=#result.data?.name")
    @PatchMapping("/{uuid}")
    public ResultVO<PasskeyDTO> rename(@PathVariable("uuid") String uuid, @RequestBody NameBody body) {
        return ok(passkeyService.rename(SecurityUtils.currentPrincipal().uid(), uuid, body.name()));
    }

    @Operation(summary = "Remove a Passkey")
    @SuccessApiResponse
    @Audited(value = AuditAction.PASSKEY_REMOVE, type = AuditTargetType.USER, target = "#actor", detail = "name=#result.data?.name")
    @DeleteMapping("/{uuid}")
    public ResultVO<PasskeyDTO> remove(@PathVariable("uuid") String uuid) {
        return ok(passkeyService.remove(SecurityUtils.currentPrincipal().uid(), uuid));
    }

    @Operation(summary = "Start a Confirmation", description = "Options for navigator.credentials.get(). Send the answer "
            + "(AuthenticationResponseJSON) as `passkey` instead of `password` to an operation that needs the account "
            + "password. It works once, within 5 minutes, in this session.")
    @SuccessApiResponse
    @PostMapping("/confirm/options")
    public ResultVO<Map<String, Object>> confirmOptions() {
        return ok(passkeyService.confirmOptions(user()));
    }

    private User user() {
        return userMapper.selectById(SecurityUtils.currentPrincipal().uid());
    }

    private static <T> ResultVO<T> ok(T data) {
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success", data);
    }
}
