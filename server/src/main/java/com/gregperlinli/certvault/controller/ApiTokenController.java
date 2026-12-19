package com.gregperlinli.certvault.controller;

import com.gregperlinli.certvault.domain.dto.RotateApiTokenDTO;
import com.gregperlinli.certvault.domain.dto.UpdateApiTokenDTO;
import com.gregperlinli.certvault.audit.AuditAction;
import com.gregperlinli.certvault.audit.AuditTargetType;
import com.gregperlinli.certvault.audit.Audited;
import com.gregperlinli.certvault.annotation.DoesNotExistApiResponse;
import com.gregperlinli.certvault.annotation.NoDataListApiResponse;
import com.gregperlinli.certvault.annotation.NoValidSessionApiResponse;
import com.gregperlinli.certvault.annotation.NullSuccessApiResponse;
import com.gregperlinli.certvault.annotation.SuccessApiResponse;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.dto.ApiTokenDTO;
import com.gregperlinli.certvault.domain.dto.CreateApiTokenDTO;
import com.gregperlinli.certvault.domain.dto.CreatedApiTokenDTO;
import com.gregperlinli.certvault.domain.dto.PageDTO;
import com.gregperlinli.certvault.domain.vo.ResultVO;
import com.gregperlinli.certvault.security.SecurityUtils;
import com.gregperlinli.certvault.service.interfaces.IApiTokenService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * API Token Controller
 * <p>
 * Personal access tokens for the CLI and automation. These endpoints only accept an
 * interactive login (access token); API tokens cannot manage API tokens.
 *
 * @author gregPerlinLi
 * @version 3.0.0
 * @className {@code ApiTokenController}
 * @date 2026/11/30
 */
@Tag(name = "API Token", description = "Personal API token management")
@NoValidSessionApiResponse
@RequestMapping("/api/v1")
@RestController
public class ApiTokenController {

    @Resource
    IApiTokenService apiTokenService;

    @Operation(summary = "List API Token Permissions",
            description = "Fine-grained permissions that can be granted to an API token, grouped by scope, with the "
                    + "lowest account role able to grant each and whether it must be selected explicitly")
    @SuccessApiResponse
    @PreAuthorize("hasAnyRole('USER', 'ADMIN', 'SUPERADMIN')")
    @GetMapping(value = "/user/token/permissions")
    public ResultVO<java.util.List<java.util.Map<String, Object>>> listPermissions() {
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success",
                java.util.Arrays.stream(com.gregperlinli.certvault.security.TokenPermission.values())
                        .map(p -> java.util.Map.<String, Object>of(
                                "value", p.getValue(),
                                "scope", p.scope().getValue(),
                                "minRole", p.minRole().getAccountType(),
                                "explicit", p.explicit()))
                        .toList());
    }

    @Operation(summary = "List API Tokens", description = "List the API tokens of the current user")
    @NoDataListApiResponse
    @SuccessApiResponse
    @PreAuthorize("hasAnyRole('USER', 'ADMIN', 'SUPERADMIN')")
    @GetMapping(value = "/user/token")
    public ResultVO<PageDTO<ApiTokenDTO>> listTokens(@Parameter(name = "keyword", description = "Search keywords (name, prefix or owner)", example = "ci")
                                                     @RequestParam(value = "keyword", required = false) String keyword,
                                                     @Parameter(name = "status", description = "Status filter: active, expired, revoked", example = "active")
                                                     @RequestParam(value = "status", required = false) String status,
                                                     @Parameter(name = "orderBy", description = "Order by field: name, owner, prefix, scopes, status, expiresAt, lastUsedAt, createdAt", example = "createdAt")
                                                     @RequestParam(value = "orderBy", required = false) String orderBy,
                                                     @Parameter(name = "isAsc", description = "Ascending or descending", example = "false")
                                                     @RequestParam(value = "isAsc", required = false, defaultValue = "true") Boolean isAsc,
                                                     @Parameter(name = "page", description = "Page number", example = "1")
                                                     @RequestParam(value = "page", defaultValue = "1") Integer page,
                                                     @Parameter(name = "limit", description = "Page size", example = "10")
                                                     @RequestParam(value = "limit", defaultValue = "10") Integer limit) {
        PageDTO<ApiTokenDTO> result = apiTokenService.listTokens(SecurityUtils.currentUsername(), keyword, status, page, limit, isAsc, orderBy);
        if ( result.getList() == null ) {
            return new ResultVO<>(ResultStatusCodeConstant.NOT_FIND.getResultCode(), "No data", result);
        }
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success", result);
    }

    @Operation(
            summary = "Create API Token",
            description = "Create an API token. The token value is only returned in this response.",
            responses = @ApiResponse(
                    responseCode = "200",
                    description = "Created",
                    content = @Content(schema = @Schema(implementation = ResultVO.CreatedApiTokenResult.class))
            )
    )
    @PreAuthorize("hasAnyRole('USER', 'ADMIN', 'SUPERADMIN')")
    @Audited(value = AuditAction.TOKEN_CREATE, type = AuditTargetType.TOKEN, targetAfter = "#result.data?.info?.uuid",
            detail = {"name=#dto.name", "scopes=#dto.scopes", "permissions=#dto.permissions",
                    "expiresAt=#result.data?.info?.expiresAt"})
    @PostMapping(value = "/user/token")
    public ResultVO<CreatedApiTokenDTO> createToken(@io.swagger.v3.oas.annotations.parameters.RequestBody(description = "Token request")
                                                    @RequestBody CreateApiTokenDTO dto) {
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success",
                apiTokenService.createToken(SecurityUtils.currentUsername(), dto));
    }

    @Operation(summary = "Update API Token",
            description = "Change the name, scopes, permissions or expiry of an API token of the current user. Omitted "
                    + "fields are kept; scopes and permissions are replaced together. The token value does not change. "
                    + "Revoked tokens cannot be changed.")
    @DoesNotExistApiResponse
    @SuccessApiResponse
    @PreAuthorize("hasAnyRole('USER', 'ADMIN', 'SUPERADMIN')")
    @Audited(value = AuditAction.TOKEN_UPDATE, type = AuditTargetType.TOKEN, target = "#uuid",
            detail = {"name=#dto.name", "scopes=#dto.scopes", "permissions=#dto.permissions",
                    "expiresAt=#result.data?.expiresAt"})
    @PatchMapping(value = "/user/token/{uuid}")
    public ResultVO<ApiTokenDTO> updateToken(@Parameter(name = "uuid", description = "Token UUID")
                                             @PathVariable("uuid") String uuid,
                                             @io.swagger.v3.oas.annotations.parameters.RequestBody(description = "Changes")
                                             @RequestBody UpdateApiTokenDTO dto) {
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success",
                apiTokenService.updateToken(SecurityUtils.currentUsername(), uuid, dto));
    }

    @Operation(summary = "Rotate API Token",
            description = "Replace the value of an API token of the current user. The old value stops working at once; "
                    + "the new one is only returned in this response. The expiry is reset to the token's lifetime "
                    + "counted from now (never-expiring tokens stay so), unless expiresAt or expiresInDays is given. "
                    + "Expired tokens can be rotated; revoked tokens cannot.",
            responses = @ApiResponse(
                    responseCode = "200",
                    description = "Rotated",
                    content = @Content(schema = @Schema(implementation = ResultVO.CreatedApiTokenResult.class))
            ))
    @DoesNotExistApiResponse
    @PreAuthorize("hasAnyRole('USER', 'ADMIN', 'SUPERADMIN')")
    @Audited(value = AuditAction.TOKEN_ROTATE, type = AuditTargetType.TOKEN, target = "#uuid",
            detail = {"expiresAt=#result.data?.info?.expiresAt"})
    @PostMapping(value = "/user/token/{uuid}/rotate")
    public ResultVO<CreatedApiTokenDTO> rotateToken(@Parameter(name = "uuid", description = "Token UUID")
                                                    @PathVariable("uuid") String uuid,
                                                    @io.swagger.v3.oas.annotations.parameters.RequestBody(description = "Optional new lifetime", required = false)
                                                    @RequestBody(required = false) RotateApiTokenDTO dto) {
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success",
                apiTokenService.rotateToken(SecurityUtils.currentUsername(), uuid, dto));
    }

    @Operation(summary = "Revoke API Token", description = "Revoke an API token of the current user")
    @DoesNotExistApiResponse
    @NullSuccessApiResponse
    @PreAuthorize("hasAnyRole('USER', 'ADMIN', 'SUPERADMIN')")
    @Audited(value = AuditAction.TOKEN_REVOKE, type = AuditTargetType.TOKEN, target = "#uuid")
    @DeleteMapping(value = "/user/token/{uuid}")
    public ResultVO<Void> revokeToken(@Parameter(name = "uuid", description = "Token UUID")
                                      @PathVariable("uuid") String uuid) {
        if ( apiTokenService.revokeToken(SecurityUtils.currentUsername(), uuid) ) {
            return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success");
        }
        return new ResultVO<>(ResultStatusCodeConstant.FAILED.getResultCode(), "Failed");
    }

    @Operation(summary = "List All API Tokens", description = "List the API tokens of all users, or of one user")
    @NoDataListApiResponse
    @SuccessApiResponse
    @PreAuthorize("hasRole('SUPERADMIN')")
    @GetMapping(value = "/superadmin/token")
    public ResultVO<PageDTO<ApiTokenDTO>> listAllTokens(@Parameter(name = "username", description = "Filter by owner")
                                                        @RequestParam(value = "username", required = false) String username,
                                                        @Parameter(name = "keyword", description = "Search keywords (name, prefix or owner)", example = "ci")
                                                        @RequestParam(value = "keyword", required = false) String keyword,
                                                        @Parameter(name = "status", description = "Status filter: active, expired, revoked", example = "active")
                                                        @RequestParam(value = "status", required = false) String status,
                                                        @Parameter(name = "orderBy", description = "Order by field: name, owner, prefix, scopes, status, expiresAt, lastUsedAt, createdAt", example = "createdAt")
                                                        @RequestParam(value = "orderBy", required = false) String orderBy,
                                                        @Parameter(name = "isAsc", description = "Ascending or descending", example = "false")
                                                        @RequestParam(value = "isAsc", required = false, defaultValue = "true") Boolean isAsc,
                                                        @RequestParam(value = "page", defaultValue = "1") Integer page,
                                                        @RequestParam(value = "limit", defaultValue = "10") Integer limit) {
        PageDTO<ApiTokenDTO> result = apiTokenService.listTokens(
                username == null || username.isBlank() ? null : username, keyword, status, page, limit, isAsc, orderBy);
        if ( result.getList() == null ) {
            return new ResultVO<>(ResultStatusCodeConstant.NOT_FIND.getResultCode(), "No data", result);
        }
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success", result);
    }

    @Operation(summary = "Revoke Any API Token", description = "Revoke an API token of any user")
    @DoesNotExistApiResponse
    @NullSuccessApiResponse
    @PreAuthorize("hasRole('SUPERADMIN')")
    @Audited(value = AuditAction.TOKEN_REVOKE, type = AuditTargetType.TOKEN, target = "#uuid")
    @DeleteMapping(value = "/superadmin/token/{uuid}")
    public ResultVO<Void> revokeAnyToken(@Parameter(name = "uuid", description = "Token UUID")
                                         @PathVariable("uuid") String uuid) {
        if ( apiTokenService.revokeToken(null, uuid) ) {
            return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success");
        }
        return new ResultVO<>(ResultStatusCodeConstant.FAILED.getResultCode(), "Failed");
    }
}
