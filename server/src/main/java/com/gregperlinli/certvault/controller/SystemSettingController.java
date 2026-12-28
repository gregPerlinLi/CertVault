package com.gregperlinli.certvault.controller;

import com.gregperlinli.certvault.annotation.NoValidSessionApiResponse;
import com.gregperlinli.certvault.annotation.SuccessApiResponse;
import com.gregperlinli.certvault.audit.AuditAction;
import com.gregperlinli.certvault.audit.Audited;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.vo.ResultVO;
import com.gregperlinli.certvault.mapper.UserMapper;
import com.gregperlinli.certvault.security.IdentityProof;
import com.gregperlinli.certvault.security.IdentityVerifier;
import com.gregperlinli.certvault.security.SecurityUtils;
import com.gregperlinli.certvault.service.SystemSettingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;

/**
 * System settings. Only for superadmins signed in to the web UI, never for API tokens or OAuth applications.
 *
 * @author gregPerlinLi
 * @since 2026-12-25
 */
@Tag(name = "System Settings", description = "Settings that take precedence over environment variables")
@NoValidSessionApiResponse
@PreAuthorize("hasRole('SUPERADMIN')")
@RequestMapping("/api/v1/superadmin/settings")
@RestController
public class SystemSettingController {

    @Resource
    SystemSettingService systemSettingService;

    @Resource
    IdentityVerifier identityVerifier;

    @Resource
    UserMapper userMapper;

    public record UpdateBody(Map<String, String> values, String password, JsonNode passkey) {
    }

    @Operation(summary = "List System Settings")
    @SuccessApiResponse
    @GetMapping
    public ResultVO<List<SystemSettingService.Setting>> list() {
        return ok(systemSettingService.list());
    }

    @Operation(summary = "Change System Settings", description = "New values by key, null to go back to the environment "
            + "variable. All of them are applied or none. Needs the account password or a passkey.")
    @SuccessApiResponse
    @Audited(value = AuditAction.SETTINGS_UPDATE, detail = {"changes=#result.data",
            "keys=#body.values?.keySet()",
            "confirm=T(com.gregperlinli.certvault.security.IdentityProof).method(#body.passkey)"})
    @PatchMapping
    public ResultVO<List<SystemSettingService.Change>> update(@RequestBody UpdateBody body) {
        identityVerifier.verify(userMapper.selectById(SecurityUtils.currentPrincipal().uid()),
                new IdentityProof(body.password(), body.passkey()));
        return ok(systemSettingService.update(body.values(), SecurityUtils.currentUsername()));
    }

    private static <T> ResultVO<T> ok(T data) {
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success", data);
    }
}
