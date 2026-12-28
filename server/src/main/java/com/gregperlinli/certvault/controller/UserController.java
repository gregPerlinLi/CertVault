package com.gregperlinli.certvault.controller;

import tools.jackson.databind.JsonNode;
import com.gregperlinli.certvault.audit.AuditAction;
import com.gregperlinli.certvault.audit.AuditTargetType;
import com.gregperlinli.certvault.audit.Audited;
import com.gregperlinli.certvault.annotation.*;
import com.gregperlinli.certvault.certificate.CertAnalyzer;
import com.gregperlinli.certvault.certificate.CertConverter;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.dto.*;
import com.gregperlinli.certvault.domain.vo.ResultVO;
import com.gregperlinli.certvault.security.IdentityProof;
import com.gregperlinli.certvault.security.CertVaultPrincipal;
import com.gregperlinli.certvault.security.TokenPermission;
import com.gregperlinli.certvault.domain.exception.ParamValidateException;
import com.gregperlinli.certvault.security.SecurityUtils;
import com.gregperlinli.certvault.service.interfaces.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * User Controller
 *
 * @author gregPerlinLi
 * @version 1.0.0
 * @className {@code UserController}
 * @date 2025/3/10 20:37
 */
@Tag(name = "User", description = "Common User API")
@NoValidSessionApiResponse
@PreAuthorize("hasAnyRole('USER', 'ADMIN', 'SUPERADMIN')")
@RequestMapping("/api/v1/user")
@RestController
public class UserController {

    @Resource
    com.gregperlinli.certvault.service.MobileConfigService mobileConfigService;

    @Resource
    IUserService userService;

    @Resource
    ICaService caService;

    @Resource
    ICaBindingService caBindingService;

    @Resource
    ICertificateService certificateService;

    @Resource
    ILoginRecordService loginRecordService;

    /**
     * Get user profile
     *
     * @param request {@link HttpServletRequest} Request
     * @return {@link ResultVO} Result
     */
    @Operation(
            summary = "Get User Profile",
            description = "Retrieve user's own personal information"
    )
    @ParamNotNullApiResponse
    @DoesNotExistApiResponse
    @SuccessApiResponse
    @GetMapping(value = "/profile")
    public ResultVO<UserProfileDTO> getProfile(HttpServletRequest request) {
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(),
                "success",
                userService.getOwnProfile(SecurityUtils.currentUsername()));
    }

    /**
     * Get user's login records
     *
     * @param status Login status (-1: all, 0: offline, 1:online)
     * @param page Page number
     * @param limit Page limit
     * @param orderBy the order by field
     * @param isAsc the ascending or descending
     * @param request {@link HttpServletRequest} Request
     * @return {@link ResultVO} Result
     */
    @Operation(
            summary = "Get User Login Records",
            description = "Retrieve user's own login records (paged retrieval)"
    )
    @DoesNotExistApiResponse
    @NoDataListApiResponse
    @SuccessApiResponse
    @GetMapping(value = "/session")
    public ResultVO<PageDTO<LoginRecordDTO>> getLoginRecords(@Parameter(name = "status", description = "Login status (-1: all, 0: offline, 1:online)", example = "-1")
                                                                 @RequestParam(value = "status", defaultValue = "-1") Integer status,
                                                             @Parameter(name = "page", description = "Page number", example = "1")
                                                                 @RequestParam(value = "page", defaultValue = "1") Integer page,
                                                             @Parameter(name = "limit", description = "Page limit", example = "10")
                                                                 @RequestParam(value = "limit", defaultValue = "10") Integer limit,
                                                             @Parameter(name = "orderBy", description = "Order by field", example = "username")
                                                                 @RequestParam(value = "orderBy", required = false) String orderBy,
                                                             @Parameter(name = "isAsc", description = "Ascending or descending", example = "true")
                                                                 @RequestParam(value = "isAsc", required = false, defaultValue = "true") Boolean isAsc,
                                                             HttpServletRequest request) {
        PageDTO<LoginRecordDTO> result = loginRecordService.getUserLoginRecords(
                SecurityUtils.currentUsername(),
                status,
                SecurityUtils.currentSessionId(),
                page,
                limit,
                isAsc,
                orderBy);
        if ( result != null && result.getList() != null ) {
            return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success", result);
        }
        return new ResultVO<>(ResultStatusCodeConstant.NOT_FIND.getResultCode(), "No data", result);
    }

    /**
     * Update user profile by their own
     *
     * @param updateUserProfileDTO {@link UpdateUserProfileDTO} New user profile entity
     * @param request {@link HttpServletRequest} Request
     * @return {@link ResultVO} Result
     */
    @Operation(
            summary = "Update User Profile",
            description = "Update user's own personal information\nWrite the specific part that needs to be modified, do not include any part that does not need to be changed in the body (including keys and values).\n"
                    + "Changing the password ends all other sessions. A changed email address is not used to link an external account until a superadmin confirms it.",
            responses = {
                    @ApiResponse(
                            responseCode = "422",
                            description = "Password validation failed",
                            content = @Content(
                                    schema = @Schema(implementation = ResultVO.NullResult.class),
                                    examples = {@ExampleObject(value =
                                            """
                                            {
                                                "code": 422,
                                                "msg": "The old password is incorrect.",
                                                "data": null,
                                                "timestamp": "2025-04-04T16:16:02+08:00"
                                            }
                                            """
                                    )}
                            )
                    )
            }
    )
    @DoesNotExistApiResponse
    @NullSuccessApiResponse
    @FailedApiResponse
    @Audited(value = AuditAction.PROFILE_UPDATE, action = "T(com.gregperlinli.certvault.audit.AuditExpr).setsPassword(#updateUserProfileDTO) ? 'PASSWORD_CHANGE' : null",
            type = AuditTargetType.USER, target = "#actor", detail = "fields=T(com.gregperlinli.certvault.audit.AuditExpr).fields(#updateUserProfileDTO)")
    @PatchMapping(value = "/profile")
    public ResultVO<Void> updateProfile(@io.swagger.v3.oas.annotations.parameters.RequestBody(description = "Update user profile entity")
                                            @RequestBody UpdateUserProfileDTO updateUserProfileDTO,
                                        HttpServletRequest request) {
        if (
                userService.updateUserProfile(SecurityUtils.currentUsername(),
                        updateUserProfileDTO,
                        false,
                        SecurityUtils.currentSessionId())
        ) {
            return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success");
        }
        return new ResultVO<>(ResultStatusCodeConstant.FAILED.getResultCode(), "Failed");
    }

    /**
     * Force logout user's session
     *
     * @param uuid Login record UUID
     * @param request {@link HttpServletRequest} Request
     * @return {@link ResultVO} Result
     */
    @Operation(
            summary = "User Session Logout",
            description = "Force logout user's session"
    )
    @NotYourResourceApiResponse
    @DoesNotExistApiResponse
    @NullSuccessApiResponse
    @FailedApiResponse
    @Audited(value = AuditAction.SESSION_REVOKE, type = AuditTargetType.SESSION, target = "#uuid")
    @DeleteMapping(value = "/session/{uuid}/logout")
    public ResultVO<Void> forceLogoutSession(@Parameter(name = "uuid", description = "Login record UUID", example = "ce9aa242-796e-4baa-9f59-c82a918a9380")
                                                 @PathVariable("uuid") String uuid,
                                             HttpServletRequest request) {
        if ( loginRecordService.sessionForceLogout(SecurityUtils.currentUsername(), uuid) ) {
            return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success");
        }
        return new ResultVO<>(ResultStatusCodeConstant.FAILED.getResultCode(), "Failed");
    }

    /**
     * Force logout user themselves
     *
     * @param request {@link HttpServletRequest} Request
     * @return {@link ResultVO} Result
     */
    @Operation(
            summary = "Force Logout User",
            description = "Force logout user's all sessions"
    )
    @DoesNotExistApiResponse
    @NullSuccessApiResponse
    @FailedApiResponse
    @Audited(value = AuditAction.SESSION_REVOKE_ALL, type = AuditTargetType.USER, target = "#actor")
    @DeleteMapping(value = "/logout")
    public ResultVO<Void> forceLogoutUser(HttpServletRequest request) {
        if ( loginRecordService.userForceLogout(SecurityUtils.currentUsername()) ) {
            return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success");
        }
        return new ResultVO<>(ResultStatusCodeConstant.FAILED.getResultCode(), "Failed");
    }

    /**
     * Get user's CA list
     *
     * @param keyword Search keywords
     * @param page Page number
     * @param limit Page limit
     * @param orderBy the order by field
     * @param isAsc the ascending or descending
     * @param request {@link HttpServletRequest} Request
     * @return {@link ResultVO} Result
     */
    @Operation(
            summary = "Get User CA List",
            description = "Retrieve all CA information bound to your own account (paged retrieval)"
    )
    @DoesNotExistApiResponse
    @NoDataListApiResponse
    @SuccessApiResponse
    @GetMapping(value = "/cert/ca")
    public ResultVO<PageDTO<CaInfoDTO>> getCas(@Parameter(name = "keyword", description = "Search keywords (Can be UUID, comments)", example = "3885be11-4084-4538-9fa0-70ffe4c4cbe0")
                                                   @RequestParam(value = "keyword", required = false) String keyword,
                                               @Parameter(name = "status", description = "Validity filter: pending, active, expiring, expired, due (expires within 90 days or expired in the last 30)", example = "active")
                                                   @RequestParam(value = "status", required = false) String status,
                                               @Parameter(name = "algorithm", description = "Key algorithm filter: RSA, EC, Ed25519", example = "RSA")
                                                   @RequestParam(value = "algorithm", required = false) String algorithm,
                                               @Parameter(name = "type", description = "CA type filter: root, intermediate", example = "root")
                                                   @RequestParam(value = "type", required = false) String type,
                                               @Parameter(name = "available", description = "Availability filter", example = "true")
                                                   @RequestParam(value = "available", required = false) Boolean available,
                                               @Parameter(name = "page", description = "Page number", example = "1")
                                                   @RequestParam(value = "page", defaultValue = "1") Integer page,
                                               @Parameter(name = "limit", description = "Page limit", example = "10")
                                                   @RequestParam(value = "limit", defaultValue = "10") Integer limit,
                                               @Parameter(name = "orderBy", description = "Order by field", example = "username")
                                                   @RequestParam(value = "orderBy", required = false) String orderBy,
                                               @Parameter(name = "isAsc", description = "Ascending or descending", example = "true")
                                                   @RequestParam(value = "isAsc", required = false, defaultValue = "true") Boolean isAsc,
                                               HttpServletRequest request) {
        PageDTO<CaInfoDTO> result = caService.getBoundCas(keyword,
                new CertFilter(status, algorithm, type, available),
                SecurityUtils.currentUsername(),
                page,
                limit,
                isAsc,
                orderBy);
        if ( result != null && result.getList() != null ) {
            return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success", result);
        }
        return new ResultVO<>(ResultStatusCodeConstant.NOT_FIND.getResultCode(), "No data", result);
    }

    /**
     * Get CA certificate
     *
     * @param uuid CA uuid
     * @param isChain whether to get the certificate chain
     * @param request {@link HttpServletRequest} Request
     * @return {@link ResultVO} Result
     */
    @Operation(
            summary = "Get CA Certificate",
            description = "Obtain the CA certificate allocated to the user"
    )
    @NotYourResourceApiResponse
    @DoesNotExistApiResponse
    @SuccessApiResponse
    @NoDataApiResponse
    @GetMapping(value = "/cert/ca/{uuid}/cer")
    public ResultVO<String> getCaCert(@Parameter(name = "uuid", description = "CA UUID", example = "3885be11-4084-4538-9fa0-70ffe4c4cbe0")
                                          @PathVariable("uuid") String uuid,
                                      @Parameter(name = "isChain", description = "Whether to get the certificate chain", example = "true")
                                          @RequestParam(value = "isChain", defaultValue = "false", required = false) Boolean isChain,
                                      @Parameter(name = "needRootCa", description = "Whether to get the root CA certificate in the chain", example = "true")
                                          @RequestParam(value = "needRootCa", defaultValue = "true", required = false) Boolean needRootCa,
                                      @Parameter(name = "anchor", description = "UUID of the root the chain ends at, one of those listed by /chains (default: the usual chain)")
                                          @RequestParam(value = "anchor", required = false) String anchor,
                                      HttpServletRequest request) throws Exception {
        String result = null;
        if ( isChain ) {
            result = caService.getCaCertChain(uuid,
                    SecurityUtils.currentUsername(), needRootCa, anchor);
        } else {
            result = caService.getCaCert(uuid,
                    SecurityUtils.currentUsername());
        }
        if ( result != null ) {
            return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success", result);
        }
        return new ResultVO<>(ResultStatusCodeConstant.NOT_FIND.getResultCode(), "No data");
    }

    /**
     * List the chains that can be exported
     */
    @Operation(
            summary = "List Certificate Chains",
            description = "Valid chains, one per root. More than one when a CA in the chain is cross-signed."
    )
    @NotYourResourceApiResponse
    @DoesNotExistApiResponse
    @SuccessApiResponse
    @GetMapping(value = "/cert/ca/{uuid}/chains")
    public ResultVO<java.util.List<com.gregperlinli.certvault.domain.dto.ChainDTO>> getCaChains(@PathVariable("uuid") String uuid)
            throws Exception {
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success",
                caService.getCaChains(uuid, SecurityUtils.currentUsername()));
    }

    /**
     * Get user's certificate list
     *
     * @param keyword Search keywords
     * @param page Page number
     * @param limit Page limit
     * @param orderBy the order by field
     * @param isAsc the ascending or descending
     * @param request {@link HttpServletRequest} Request
     * @return {@link ResultVO} Result
     */
    @Operation(
            summary = "Get User Certificate List",
            description = "Retrieve all certificate information for the user (paged retrieval)",
            responses = {
                    @ApiResponse(
                            responseCode = "404",
                            description = "Admin with no CA",
                            content = @Content(
                                    schema = @Schema(implementation = ResultVO.NullResult.class),
                                    examples = {@ExampleObject(value =
                                            """
                                            {
                                                "code": 404,
                                                "msg": "The admin user does not have any CA.",
                                                "data": null,
                                                "timestamp": "2025-04-04T09:45:34+08:00"
                                            }
                                            """
                                    )}
                            )
                    )
            }
    )
    @DoesNotExistApiResponse
    @NoDataListApiResponse
    @SuccessApiResponse
    @GetMapping(value = "/cert/ssl")
    public ResultVO<PageDTO<CertInfoDTO>> getCerts(@Parameter(name = "keyword", description = "Search keywords (Can be UUID, comments)", example = "72267ce5-e94a-4cdb-b35b-63f1f385b253")
                                                       @RequestParam(value = "keyword", required = false) String keyword,
                                                   @Parameter(name = "status", description = "Validity filter: pending, active, expiring, expired, due (expires within 90 days or expired in the last 30)", example = "active")
                                                       @RequestParam(value = "status", required = false) String status,
                                                   @Parameter(name = "algorithm", description = "Key algorithm filter: RSA, EC, Ed25519", example = "RSA")
                                                       @RequestParam(value = "algorithm", required = false) String algorithm,
                                                   @Parameter(name = "page", description = "Page number", example = "1")
                                                       @RequestParam(value = "page", defaultValue = "1") Integer page,
                                                   @Parameter(name = "limit", description = "Page limit", example = "10")
                                                       @RequestParam(value = "limit", defaultValue = "10") Integer limit,
                                                   @Parameter(name = "orderBy", description = "Order by field", example = "username")
                                                       @RequestParam(value = "orderBy", required = false) String orderBy,
                                                   @Parameter(name = "isAsc", description = "Ascending or descending", example = "true")
                                                       @RequestParam(value = "isAsc", required = false, defaultValue = "true") Boolean isAsc,
                                                   HttpServletRequest request) {
        PageDTO<CertInfoDTO> result = certificateService.getCertificates(keyword,
                new CertFilter(status, algorithm, null, null),
                SecurityUtils.currentUsername(),
                page,
                limit,
                isAsc,
                orderBy);
        if ( result != null && result.getList() != null ) {
            return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success", result);
        }
        return new ResultVO<>(ResultStatusCodeConstant.NOT_FIND.getResultCode(), "No data", result);
    }

    /**
     * Get SSL certificate
     *
     * @param uuid Certificate uuid
     * @param isChain whether to get the certificate chain
     * @param request {@link HttpServletRequest} Request
     * @return {@link ResultVO} Result
     */
    @Operation(
            summary = "Get SSL Certificate",
            description = "Retrieve the SSL certificate allocated to the user"
    )
    @NotYourResourceApiResponse
    @DoesNotExistApiResponse
    @SuccessApiResponse
    @NoDataApiResponse
    @GetMapping(value = "/cert/ssl/{uuid}/cer")
    public ResultVO<String> getCertificateCert(@Parameter(name = "uuid", description = "SSL certificate UUID", example = "3885be11-4084-4538-9fa0-70ffe4c4cbe0")
                                                   @PathVariable("uuid") String uuid,
                                               @Parameter(name = "isChain", description = "Whether to get the certificate chain", example = "true")
                                                   @RequestParam(value = "isChain", defaultValue = "false") Boolean isChain,
                                               @Parameter(name = "needRootCa", description = "Whether to get the root CA certificate in the chain", example = "true")
                                                   @RequestParam(value = "needRootCa", defaultValue = "true", required = false) Boolean needRootCa,
                                               @Parameter(name = "anchor", description = "UUID of the root the chain ends at, one of those listed by /chains (default: the usual chain)")
                                                   @RequestParam(value = "anchor", required = false) String anchor,
                                               HttpServletRequest request) throws Exception {
        String result = null;
        if ( isChain ) {
            result = certificateService.getCertificateCertChain(uuid,
                    SecurityUtils.currentUsername(), needRootCa, anchor);
        } else {
            result = certificateService.getCertificateCert(uuid,
                    SecurityUtils.currentUsername());
        }
        if ( result != null ) {
            return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success", result);
        }
        return new ResultVO<>(ResultStatusCodeConstant.NOT_FIND.getResultCode(), "No data");
    }

    /**
     * List the chains that can be exported
     */
    @Operation(
            summary = "List Certificate Chains",
            description = "Valid chains, one per root. More than one when a CA in the chain is cross-signed."
    )
    @NotYourResourceApiResponse
    @DoesNotExistApiResponse
    @SuccessApiResponse
    @GetMapping(value = "/cert/ssl/{uuid}/chains")
    public ResultVO<java.util.List<com.gregperlinli.certvault.domain.dto.ChainDTO>> getCertificateChains(@PathVariable("uuid") String uuid)
            throws Exception {
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success",
                certificateService.getCertificateChains(uuid, SecurityUtils.currentUsername()));
    }

    /**
     * Get SSL certificate private key
     *
     * @param uuid Certificate uuid
     * @param request {@link HttpServletRequest} Request
     * @return {@link ResultVO} Result
     * @throws Exception e exception
     */
    @Operation(
            summary = "Get SSL Certificate Private Key",
            description = "Retrieve the private key of the SSL certificate (Need user password verify)"
    )
    @PasswordValidationFailedApiResponse
    @NotYourResourceApiResponse
    @DoesNotExistApiResponse
    @SuccessApiResponse
    @NoDataApiResponse
    @Audited(value = AuditAction.SSL_PRIVKEY_EXPORT, type = AuditTargetType.SSL, target = "#uuid", required = true,
            detail = "confirm=T(com.gregperlinli.certvault.security.IdentityProof).method(#confirmPassword.get('passkey'))")
    @PostMapping(value = "/cert/ssl/{uuid}/privkey")
    public ResultVO<String> getCertificatePrivkey(@Parameter(name = "uuid", description = "SSL certificate UUID", example = "3885be11-4084-4538-9fa0-70ffe4c4cbe0")
                                                      @PathVariable("uuid") String uuid,
                                                  @io.swagger.v3.oas.annotations.parameters.RequestBody(
                                                          description = "Account password, or the answer of a passkey as `passkey`",
                                                          content = @Content(
                                                                  examples = {@ExampleObject(value =
                                                                          """
                                                                          {
                                                                              "password": "123456"
                                                                          }
                                                                          """
                                                                  )}
                                                          )
                                                  )
                                                      @RequestBody JsonNode confirmPassword,
                                                  HttpServletRequest request) throws Exception {
        String result = certificateService.getCertificatePrivkey(uuid,
                IdentityProof.of(confirmPassword),
                SecurityUtils.currentUsername());
        if ( result != null ) {
            return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success", result);
        }
        return new ResultVO<>(ResultStatusCodeConstant.NOT_FIND.getResultCode(), "No data");
    }

    /**
     * Private key without a password, for automation
     */
    @Operation(
            summary = "Get SSL Certificate Private Key Unattended",
            description = "The private key of an SSL certificate of the token's owner, without a password. Only for API "
                    + "tokens with the ssl:privkey:unattended permission."
    )
    @NotYourResourceApiResponse
    @SuccessApiResponse
    @Audited(value = AuditAction.SSL_PRIVKEY_EXPORT, type = AuditTargetType.SSL, target = "#uuid", required = true,
            detail = "confirm='unattended'")
    @PostMapping(value = "/cert/ssl/{uuid}/privkey/unattended")
    public ResultVO<String> getCertificatePrivkeyUnattended(@Parameter(name = "uuid", description = "SSL certificate UUID", example = "3885be11-4084-4538-9fa0-70ffe4c4cbe0")
                                                            @PathVariable("uuid") String uuid) throws Exception {
        CertVaultPrincipal principal = SecurityUtils.currentPrincipal();
        if ( !principal.isApiToken() || !principal.allows(TokenPermission.SSL_PRIVKEY_UNATTENDED) ) {
            throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(),
                    "Only API tokens with the ssl:privkey:unattended permission can export private keys without a password.");
        }
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success",
                certificateService.getOwnCertificatePrivkey(uuid, principal.username()));
    }

    /**
     * Export an SSL certificate with its private key as an Apple configuration profile
     */
    @Operation(
            summary = "Export SSL Certificate as Apple Configuration Profile",
            description = "A .mobileconfig profile (Base64) installing the certificate and its private key as an "
                    + "identity (PKCS#12) on iOS, iPadOS, macOS and visionOS, for client authentication. Needs the "
                    + "account password, like a private key export. `p12Password` encrypts the key and is asked for "
                    + "on the device; it is not stored in the profile. `includeChain` also installs the issuing CAs. "
                    + "The key is protected like `openssl pkcs12 -legacy` (3DES, HMAC-SHA1), the only format the macOS "
                    + "keychain imports. Ed25519 certificates are rejected: Apple devices do not support them."
    )
    @PasswordValidationFailedApiResponse
    @NotYourResourceApiResponse
    @DoesNotExistApiResponse
    @SuccessApiResponse
    @Audited(value = AuditAction.SSL_PRIVKEY_EXPORT, type = AuditTargetType.SSL, target = "#uuid", required = true,
            detail = {"format='mobileconfig'", "includeChain=#body.get('includeChain')",
                    "confirm=T(com.gregperlinli.certvault.security.IdentityProof).method(#body.get('passkey'))"})
    @PostMapping(value = "/cert/ssl/{uuid}/mobileconfig")
    public ResultVO<String> getCertificateProfile(@Parameter(name = "uuid", description = "SSL certificate UUID", example = "3885be11-4084-4538-9fa0-70ffe4c4cbe0")
                                                      @PathVariable("uuid") String uuid,
                                                  @io.swagger.v3.oas.annotations.parameters.RequestBody(
                                                          description = "Account password (or the answer of a passkey as `passkey`) and private key protection",
                                                          content = @Content(
                                                                  examples = {@ExampleObject(value =
                                                                          """
                                                                          {
                                                                              "password": "123456",
                                                                              "p12Password": "device-install-secret",
                                                                              "includeChain": true
                                                                          }
                                                                          """
                                                                  )}
                                                          )
                                                  )
                                                      @RequestBody JsonNode body) throws Exception {
        byte[] profile = mobileConfigService.identityProfile(uuid,
                IdentityProof.of(body),
                SecurityUtils.currentUsername(),
                body.path("p12Password").asString(),
                body.path("includeChain").asBoolean(true));
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success",
                java.util.Base64.getEncoder().encodeToString(profile));
    }

    /**
     * Update certificate comment
     *
     * @param uuid Certificate uuid
     * @param updateComment Update comment entity
     * @param request       {@link HttpServletRequest} Request
     * @return {@link ResultVO} Result
     */
    @Operation(
            summary = "Update Certificate Comment",
            description = "Update the comment of the certificate"
    )
    @NotYourResourceApiResponse
    @DoesNotExistApiResponse
    @NullSuccessApiResponse
    @FailedApiResponse
    @Audited(value = AuditAction.SSL_COMMENT, type = AuditTargetType.SSL, target = "#uuid",
            detail = {"from=#target?.name()", "to=#updateComment.get('comment')"})
    @PatchMapping(value = "/cert/ssl/{uuid}/comment")
    public ResultVO<Void> updateCertComment(@Parameter(name = "uuid", description = "SSL certificate UUID", example = "3885be11-4084-4538-9fa0-70ffe4c4cbe0")
                                                @PathVariable("uuid") String uuid,
                                            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                                                    description = "Update comment",
                                                    content = @Content(
                                                            examples = {@ExampleObject(value =
                                                                    """
                                                                    {
                                                                        "comment": "New comment of the cert"
                                                                    }
                                                                    """
                                                            )}
                                                    )
                                            )
                                                @RequestBody JsonNode updateComment,
                                            HttpServletRequest request) {
        Boolean result = certificateService.updateCertComment(uuid,
                updateComment.get("comment").asString(), SecurityUtils.currentUsername());
        if ( result ) {
            return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success");
        }
        return new ResultVO<>(ResultStatusCodeConstant.FAILED.getResultCode(), "Failed");
    }

    /**
     * Request certificate
     *
     * @param requestCertDTO {@link RequestCertDTO} Request certificate entity
     * @param request {@link HttpServletRequest} Request
     * @return {@link ResultVO} Result
     * @throws Exception e exception
     */
    @Operation(
            summary = "Request Certificate",
            description = "Request a new SSL certificate",
            responses = {
                    @ApiResponse(
                            responseCode = "200",
                            description = "Success",
                            content = @Content(
                                    schema = @Schema(implementation = ResultVO.CertResponseResult.class),
                                    examples = {@ExampleObject(value =
                                            """
                                            {
                                                "code": 200,
                                                "message": "Success",
                                                "data": {
                                                    "uuid": "2f2d63a8-b29c-4404-ae10-81f5ff023a69",
                                                    "algorithm": "RSA",
                                                    "keySize": 2048,
                                                    "privkey": "LS0tLS1CRUdJTiBQUklWQVRFIEtFWS0tLS0tCk1JSUV2Z0lCQU...",
                                                    "cert": "LS0tLS1CRUdJTiBDRVJUSUZJQ0FURS0tLS0tCk...",
                                                    "caUuid": "3885be11-4084-4538-9fa0-70ffe4c4cbe0",
                                                    "notBefore": "2025-03-22T23:05:54+08:00",
                                                    "notAfter": "2035-03-20T23:05:54+08:00",
                                                    "comment": "CertVault Website SSL Certificate"
                                                }
                                            }
                                            """
                                    )}
                            )
                    )
            }
    )
    @NotYourResourceApiResponse
    @DoesNotExistApiResponse
    @FailedApiResponse
    @Audited(value = AuditAction.SSL_ISSUE, type = AuditTargetType.SSL, targetAfter = "#result.data?.uuid",
            detail = {"ca=#requestCertDTO.caUuid", "commonName=#requestCertDTO.commonName", "algorithm=#requestCertDTO.algorithm",
                    "keySize=#requestCertDTO.keySize", "expiry=#requestCertDTO.expiry"})
    @PostMapping(value = "/cert/ssl")
    public ResultVO<ResponseCertDTO> requestCert(@io.swagger.v3.oas.annotations.parameters.RequestBody(description = "Request certificate entity")
                                                     @RequestBody RequestCertDTO requestCertDTO,
                                                 HttpServletRequest request) throws Exception {
        ResponseCertDTO result = certificateService.requestCert(requestCertDTO,
                SecurityUtils.currentUsername());
        if ( result != null ) {
            return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success", result);
        }
        return new ResultVO<>(ResultStatusCodeConstant.FAILED.getResultCode(), "Failed");
    }

    /**
     * Renew certificate
     *
     * @param oldCertUuid Old certificate uuid
     * @param expiry New expiry
     * @param request {@link HttpServletRequest} Request
     * @return {@link ResultVO} Result
     * @throws Exception e exception
     */
    @Operation(
            summary = "Renew Certificate",
            description = "Renew the SSL certificate",
            responses = {
                    @ApiResponse(
                            responseCode = "200",
                            description = "Success",
                            content = @Content(
                                    schema = @Schema(implementation = ResultVO.CertResponseResult.class),
                                    examples = {@ExampleObject(value =
                                            """
                                            {
                                                "code": 200,
                                                "message": "Success",
                                                "data": {
                                                    "uuid": "2f2d63a8-b29c-4404-ae10-81f5ff023a69",
                                                    "algorithm": "RSA",
                                                    "keySize": 2048,
                                                    "privkey": null,
                                                    "cert": "LS0tLS1CRUdJTiBDRVJUSUZJQ0FURS0tLS0tCk...",
                                                    "caUuid": "3885be11-4084-4538-9fa0-70ffe4c4cbe0",
                                                    "notBefore": "2025-03-22T23:05:54+08:00",
                                                    "notAfter": "2035-03-20T23:05:54+08:00",
                                                    "comment": "CertVault Website SSL Certificate"
                                                }
                                            }
                                            """
                                    )}
                            )
                    )
            }
    )
    @SuccessAndFailedApiResponse
    @NotYourResourceApiResponse
    @DoesNotExistApiResponse
    @Audited(value = AuditAction.SSL_RENEW, type = AuditTargetType.SSL, target = "#oldCertUuid", targetAfter = "#result.data?.uuid",
            detail = {"renewedFrom=#oldCertUuid", "expiry=#expiry.get('expiry')", "revokeOld=#expiry.get('revokeOld')"})
    @PutMapping(value = "/cert/ssl/{uuid}")
    public ResultVO<ResponseCertDTO> renewCert(@Parameter(name = "uuid", description = "SSL certificate UUID", example = "3885be11-4084-4538-9fa0-70ffe4c4cbe0")
                                                   @PathVariable("uuid") String oldCertUuid,
                                               @io.swagger.v3.oas.annotations.parameters.RequestBody(
                                                       description = "New expiry",
                                                       content = @Content(
                                                               examples = {@ExampleObject(value =
                                                                       """
                                                                       {
                                                                           "expiry": 365,
                                                                           "revokeOld": false
                                                                       }
                                                                       """
                                                               )}
                                                       )
                                               )
                                                   @RequestBody JsonNode expiry,
                                               HttpServletRequest request) throws Exception {
        ResponseCertDTO result = certificateService.renewCert(oldCertUuid,
                expiry.get("expiry").asInt(),
                SecurityUtils.currentUsername(),
                expiry.hasNonNull("revokeOld") && expiry.get("revokeOld").asBoolean());
        if ( result != null ) {
            return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success", result);
        }
        return new ResultVO<>(ResultStatusCodeConstant.FAILED.getResultCode(), "Failed");
    }

    /**
     * Delete certificate
     *
     * @param uuid Certificate uuid
     * @param request {@link HttpServletRequest} Request
     * @return {@link ResultVO} Result
     */
    @Operation(
            summary = "Delete Certificate",
            description = "Delete the SSL certificate"
    )
    @NotYourResourceApiResponse
    @DoesNotExistApiResponse
    @NullSuccessApiResponse
    @FailedApiResponse
    @Audited(value = AuditAction.SSL_DELETE, type = AuditTargetType.SSL, target = "#uuid",
            detail = "revokeReason=#revokeReason")
    @DeleteMapping(value = "/cert/ssl/{uuid}")
    public ResultVO<Void> deleteCert(@Parameter(name = "uuid", description = "SSL certificate UUID", example = "3885be11-4084-4538-9fa0-70ffe4c4cbe0")
                                         @PathVariable("uuid") String uuid,
                                     @Parameter(name = "revokeReason", description = "Also revoke the certificate if it has not expired, with this RFC 5280 reason code (5 = cessationOfOperation). Omit to only delete.", example = "5")
                                         @RequestParam(value = "revokeReason", required = false) Integer revokeReason,
                                     HttpServletRequest request) {
        Boolean result = certificateService.deleteCert(uuid,
                SecurityUtils.currentUsername(), revokeReason);
        if ( result ) {
            return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success");
        }
        return new ResultVO<>(ResultStatusCodeConstant.FAILED.getResultCode(), "Failed");
    }

    /**
     * Revoke an SSL certificate
     */
    @Operation(
            summary = "Revoke Certificate",
            description = "Put the SSL certificate on its CA's CRL. Reasons (RFC 5280): 0 unspecified, 1 keyCompromise, "
                    + "3 affiliationChanged, 4 superseded, 5 cessationOfOperation, 9 privilegeWithdrawn (admins only). "
                    + "keyCompromise also revokes every earlier version of the certificate, which shares its key; "
                    + "`allVersions` does the same for other reasons. `invalidityDate` (ISO date-time) is kept for keyCompromise."
    )
    @SuccessAndFailedApiResponse
    @NotYourResourceApiResponse
    @DoesNotExistApiResponse
    @Audited(value = AuditAction.SSL_REVOKE, type = AuditTargetType.SSL, target = "#uuid",
            detail = {"reason=#body.get('reason')", "serials=#result.data", "allVersions=#body.get('allVersions')"})
    @PostMapping(value = "/cert/ssl/{uuid}/revoke")
    public ResultVO<List<String>> revokeCert(@Parameter(name = "uuid", description = "SSL certificate UUID", example = "3885be11-4084-4538-9fa0-70ffe4c4cbe0")
                                                 @PathVariable("uuid") String uuid,
                                             @io.swagger.v3.oas.annotations.parameters.RequestBody(
                                                     description = "Revocation",
                                                     content = @Content(examples = {@ExampleObject(value =
                                                             """
                                                             {
                                                                 "reason": 1,
                                                                 "invalidityDate": "2026-12-01T08:00:00",
                                                                 "allVersions": false
                                                             }
                                                             """
                                                     )})
                                             )
                                                 @RequestBody JsonNode body) {
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Revoked",
                certificateService.revokeCert(uuid, SecurityUtils.currentUsername(),
                        body.hasNonNull("reason") ? body.get("reason").asInt() : 0,
                        invalidityDate(body),
                        body.hasNonNull("allVersions") && body.get("allVersions").asBoolean()));
    }

    static java.time.LocalDateTime invalidityDate(JsonNode body) {
        if ( !body.hasNonNull("invalidityDate") || body.get("invalidityDate").asString().isBlank() ) {
            return null;
        }
        try {
            String v = body.get("invalidityDate").asString();
            return v.endsWith("Z") || v.matches(".*[+-]\\d\\d:\\d\\d$")
                    ? java.time.OffsetDateTime.parse(v).atZoneSameInstant(java.time.ZoneId.systemDefault()).toLocalDateTime()
                    : java.time.LocalDateTime.parse(v);
        } catch ( Exception e ) {
            throw new com.gregperlinli.certvault.domain.exception.ParamValidateException(
                    ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), "Invalid invalidityDate.");
        }
    }

    /**
     * Get certificate details
     *
     * @param certBase64 Certificate Base64
     * @return {@link ResultVO} Result
     * @throws Exception e exception
     */
    @Operation(
            summary = "Analyze Certificate",
            description = "Certificate parser, used for parsing certificate information"
    )
    @SuccessApiResponse
    @PostMapping(value = "/cert/analyze")
    public ResultVO<CertificateDetailsDTO> analyzeCertificate(@io.swagger.v3.oas.annotations.parameters.RequestBody(
                                                                         description = "Certificate Base64",
                                                                         content = @Content(
                                                                                 examples = {@ExampleObject(value =
                                                                                         """
                                                                                         {
                                                                                             "cert": "MIIB+zCCAVigAwIBAgIQJz+JlZg97kbB6ZnzUfe8pYDANBgk..."
                                                                                         }
                                                                                         """
                                                                                 )}
                                                                         )
                                                                 )
                                                                     @RequestBody JsonNode certBase64) throws Exception {
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(),
                "success",
                new CertificateDetailsDTO(CertAnalyzer.analyzeCertificate(
                        requireField(certBase64, "cert", "The certificate cannot be empty."))));
    }

    /**
     * Inspect a certificate, certificate chain or private key, detecting the type
     *
     * @param body {@code {"input": base64}} of PEM text or DER bytes
     * @return {@link ResultVO} detected type and analysis
     * @throws Exception e exception
     */
    @Operation(
            summary = "Inspect (auto-detect)",
            description = "Detects whether the input is a certificate, a certificate chain, a private key "
                    + "(PEM or DER) or a PKCS#12 (PFX) file and returns the matching analysis. For a protected PFX "
                    + "send the password in `password`; without it the result only says that a password is required."
    )
    @SuccessApiResponse
    @ParamNotNullApiResponse
    @PostMapping(value = "/cert/inspect")
    public ResultVO<InspectResultDTO> inspect(@io.swagger.v3.oas.annotations.parameters.RequestBody(
                                                      description = "Base64 of PEM text or DER bytes",
                                                      content = @Content(
                                                              examples = {@ExampleObject(value =
                                                                      """
                                                                      {
                                                                          "input": "LS0tLS1CRUdJTiBDRVJUSUZJQ0FURS0tLS0t...",
                                                                          "password": "optional, for PFX files"
                                                                      }
                                                                      """
                                                              )}
                                                      )
                                              )
                                              @RequestBody JsonNode body) throws Exception {
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(),
                "success",
                CertAnalyzer.inspect(requireField(body, "input", "The input cannot be empty."),
                        body.hasNonNull("password") ? body.get("password").asString() : null,
                        caService.platformCaLookup(SecurityUtils.currentUsername())));
    }

    private static String requireField(JsonNode body, String field, String msg) {
        JsonNode node = body == null ? null : body.get(field);
        if ( node == null || node.isNull() || node.asString().isBlank() ) {
            throw new com.gregperlinli.certvault.domain.exception.ParamValidateException(
                    ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), msg);
        }
        return node.asString();
    }

    /**
     * Analyze a certificate chain
     *
     * @param chainBase64 Base64 of one or more PEM certificates
     * @return {@link ResultVO} chain ordered from the leaf to the root
     * @throws Exception e exception
     */
    @Operation(
            summary = "Analyze Certificate Chain",
            description = "Splits concatenated PEM certificates, links each to its issuer by signature "
                    + "and returns them ordered from the leaf to the root"
    )
    @SuccessApiResponse
    @ParamNotNullApiResponse
    @PostMapping(value = "/cert/chain/analyze")
    public ResultVO<CertChainDTO> analyzeCertificateChain(@io.swagger.v3.oas.annotations.parameters.RequestBody(
                                                                    description = "Certificate chain Base64",
                                                                    content = @Content(
                                                                            examples = {@ExampleObject(value =
                                                                                    """
                                                                                    {
                                                                                        "chain": "LS0tLS1CRUdJTiBDRVJUSUZJQ0FURS0tLS0t..."
                                                                                    }
                                                                                    """
                                                                            )}
                                                                    )
                                                            )
                                                          @RequestBody JsonNode chainBase64) throws Exception {
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(),
                "success",
                CertAnalyzer.analyzeChain(requireField(chainBase64, "chain", "The certificate chain cannot be empty."),
                        caService.platformCaLookup(SecurityUtils.currentUsername())));
    }

    @Operation(
            summary = "Analyze Private Key",
            description = "Private key parser, used for parsing private key information"
    )
    @SuccessApiResponse
    @PostMapping(value = "/cert/privkey/analyze")
    public ResultVO<PrivkeyDetailsDTO> analyzePrivateKey(@io.swagger.v3.oas.annotations.parameters.RequestBody(
                                                                 description = "Private key Base64",
                                                                 content = @Content(
                                                                         examples = {@ExampleObject(value =
                                                                                 """
                                                                                 {
                                                                                     "privkey": "MIIEvQIBADANBgkqhkiG9w0BAQEFAASCBKcwggSjAgEAAoIBAQC1GAQWvotGCPu1QAB14hzKF5C2bc9WRecF..."
                                                                                 }
                                                                                 """
                                                                         )}
                                                                 )
                                                           )
                                                             @RequestBody JsonNode privkeyBase64) throws Exception {
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(),
                "success",
                new PrivkeyDetailsDTO(CertAnalyzer.analyzePrivkey(
                        requireField(privkeyBase64, "privkey", "The private key cannot be empty."))));
    }

    /**
     * Convert PEM to PKCS12
     *
     * @param pemCertPrivkeyPassword {@link JsonNode} PEM certificate and private key and password
     * @return {@link ResultVO} Result
     * @throws Exception e exception
     */
    @Operation(
            summary = "Convert PEM to PFX(PKCS12)",
            description = "Convert PEM format certificate and private key to PFX(PKCS12) format. Protected with "
                    + "AES-256-CBC (PBKDF2-HMAC-SHA256) and an HMAC-SHA256 MAC; set `compatible` to true for "
                    + "PBE-SHA1-3DES and HMAC-SHA1, which older Windows and macOS versions can import."
    )
    @ParamNotNullApiResponse
    @SuccessApiResponse
    @PostMapping(value = "/cert/convert/pem/to/pfx")
    public ResultVO<String> convertPemToPfx(@io.swagger.v3.oas.annotations.parameters.RequestBody(
                                                    description = "Certificate Base64",
                                                    content = @Content(
                                                            examples = {@ExampleObject(value =
                                                                    """
                                                                    {
                                                                        "cert": "MIIB+zCCAVigAwIBAgIQJz+JlZg97kbB6ZnzUfe8pYDANBgk...",
                                                                        "privkey": "LS0tLS1CRUdJTiBQUklWQVRFIEtFWS0tLS0tCk1JSUV2Z0lCQU...",
                                                                        "password": "password",
                                                                        "compatible": false
                                                                    }
                                                                    """
                                                            )}
                                                    )
                                            )
                                                @RequestBody JsonNode pemCertPrivkeyPassword) throws Exception {
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(),
                "Success",
                CertConverter.convertFromPemToPfx(
                        requireField(pemCertPrivkeyPassword, "cert", "At least a certificate must be provided."),
                        ( pemCertPrivkeyPassword.get("privkey") != null ) ? pemCertPrivkeyPassword.get("privkey").asString() : null,
                        ( pemCertPrivkeyPassword.get("password") != null) ? pemCertPrivkeyPassword.get("password").asString() : null,
                        pemCertPrivkeyPassword.hasNonNull("compatible") && pemCertPrivkeyPassword.get("compatible").asBoolean()
                )
        );
    }

    /**
     * Convert PEM to DER
     *
     * @param certPrivkeyDTO {@link CertPrivkeyDTO} Certificate and private key
     * @return {@link ResultVO} Result
     * @throws Exception e exception
     */
    @Operation(
            summary = "Convert PEM to DER",
            description = "Convert PEM format certificate and private key to DER format"
    )
    @ParamNotNullApiResponse
    @SuccessApiResponse
    @PostMapping(value = "/cert/convert/pem/to/der")
    public ResultVO<CertPrivkeyDTO> convertPemToDer(@io.swagger.v3.oas.annotations.parameters.RequestBody(description = "Base64 encoded Certificate and Private Key Information")
                                                        @RequestBody CertPrivkeyDTO certPrivkeyDTO) throws Exception {
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(),
                "Success",
                new CertPrivkeyDTO(
                        CertConverter.convertFromPemToDer(
                                certPrivkeyDTO.getCert(),
                                certPrivkeyDTO.getPrivkey()
                        )
                )
        );
    }

    /**
     * Convert DER to PEM
     *
     * @param certPrivkeyDTO {@link CertPrivkeyDTO} Certificate and private key
     * @return {@link ResultVO} Result
     * @throws Exception e exception
     */
    @Operation(
            summary = "Convert DER to PEM",
            description = "Convert DER format certificate and private key to PEM format"
    )
    @ParamNotNullApiResponse
    @SuccessApiResponse
    @PostMapping(value = "/cert/convert/der/to/pem")
    public ResultVO<CertPrivkeyDTO> convertDerToPem(@io.swagger.v3.oas.annotations.parameters.RequestBody(description = "Base64 encoded Certificate and Private Key Information")
                                                        @RequestBody CertPrivkeyDTO certPrivkeyDTO) throws Exception {
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(),
                "Success",
                new CertPrivkeyDTO(
                        CertConverter.convertFromDerToPem(
                                certPrivkeyDTO.getCert(),
                                certPrivkeyDTO.getPrivkey()
                        )
                )
        );
    }

    /**
     * Count bound CA
     *
     * @param request {@link HttpServletRequest} Request
     * @return {@link ResultVO} Result
     */
    @Operation(
            summary = "Count Bound CA",
            description = "Count the number of CA bound to the current user"
    )
    @SuccessApiResponse
    @GetMapping(value = "/cert/ca/count")
    public ResultVO<Long> countBoundCa(HttpServletRequest request) {
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(),
                "Success",
                caBindingService.countBoundCa(SecurityUtils.currentUsername()));
    }

    /**
     * Count the number of user requested certificates
     *
     * @param request {@link HttpServletRequest} Request
     * @return {@link ResultVO} Result
     */
    @Operation(
            summary = "Count the number of user requested certificates",
            description = "Count the number of user requested certificates"
    )
    @SuccessApiResponse
    @GetMapping(value = "/cert/ssl/count")
    public ResultVO<Long> countRequestedCertificates(HttpServletRequest request) {
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(),
                "Success",
                certificateService.countCertificates(SecurityUtils.currentUsername()));
    }

}
