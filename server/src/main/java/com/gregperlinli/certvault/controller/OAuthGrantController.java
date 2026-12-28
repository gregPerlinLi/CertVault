package com.gregperlinli.certvault.controller;

import com.gregperlinli.certvault.annotation.DoesNotExistApiResponse;
import com.gregperlinli.certvault.annotation.NoValidSessionApiResponse;
import com.gregperlinli.certvault.annotation.SuccessApiResponse;
import com.gregperlinli.certvault.audit.AuditAction;
import com.gregperlinli.certvault.audit.AuditTargetType;
import com.gregperlinli.certvault.audit.Audited;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.dto.PageDTO;
import com.gregperlinli.certvault.domain.vo.ResultVO;
import com.gregperlinli.certvault.oauth.OAuthGrantService;
import com.gregperlinli.certvault.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Set;

/**
 * Answering OAuth authorization requests and managing authorized applications. Needs an interactive sign-in:
 * applications and API tokens cannot authorize anything.
 *
 * @author gregPerlinLi
 * @since 2026-12-23
 */
@Tag(name = "OAuth", description = "Authorized applications: AI clients (MCP) and the CertVault CLI")
@NoValidSessionApiResponse
@RequestMapping("/api/v1")
@RestController
public class OAuthGrantController {

    private static final String ANY_USER = "hasAnyRole('USER', 'ADMIN', 'SUPERADMIN')";

    @Resource
    OAuthGrantService grantService;

    /**
     * The user's answer
     *
     * @param scopes permissions granted, a subset of those requested
     */
    public record Decision(boolean approve, Set<String> scopes) {
    }

    /**
     * Where the browser goes next
     */
    public record Redirect(String redirectUrl) {
    }

    @Operation(summary = "Get Authorization Request", description = "What an application asks for, for the consent page")
    @SuccessApiResponse
    @DoesNotExistApiResponse
    @PreAuthorize(ANY_USER)
    @GetMapping(value = "/user/oauth/request/{ticket}")
    public ResultVO<OAuthGrantService.Request> request(@PathVariable("ticket") String ticket) {
        return ok(grantService.request(SecurityUtils.currentUsername(), ticket));
    }

    @Operation(summary = "Answer Authorization Request", description = "Returns the URL that takes the browser back to the application")
    @SuccessApiResponse
    @DoesNotExistApiResponse
    @PreAuthorize(ANY_USER)
    @PostMapping(value = "/user/oauth/request/{ticket}")
    public ResultVO<Redirect> decide(@PathVariable("ticket") String ticket, @RequestBody Decision decision) {
        String user = SecurityUtils.currentUsername();
        return ok(new Redirect(decision.approve() ? grantService.approve(user, ticket, decision.scopes())
                : grantService.deny(user, ticket)));
    }

    @Operation(summary = "Get Device Sign-in Request", description = "What a device code shown by the CertVault CLI asks for")
    @SuccessApiResponse
    @DoesNotExistApiResponse
    @PreAuthorize(ANY_USER)
    @GetMapping(value = "/user/oauth/device/{code}")
    public ResultVO<OAuthGrantService.Request> device(@PathVariable("code") String code) {
        return ok(grantService.device(SecurityUtils.currentUsername(), code));
    }

    @Operation(summary = "Answer Device Sign-in Request")
    @SuccessApiResponse
    @DoesNotExistApiResponse
    @PreAuthorize(ANY_USER)
    @PostMapping(value = "/user/oauth/device/{code}")
    public ResultVO<Void> decideDevice(@PathVariable("code") String code, @RequestBody Decision decision) {
        String user = SecurityUtils.currentUsername();
        if ( decision.approve() ) {
            grantService.approveDevice(user, code, decision.scopes());
        } else {
            grantService.denyDevice(user, code);
        }
        return ok(null);
    }

    @Operation(summary = "List Authorized Applications", description = "Applications the current user authorized")
    @SuccessApiResponse
    @PreAuthorize(ANY_USER)
    @GetMapping(value = "/user/oauth/app")
    public ResultVO<PageDTO<OAuthGrantService.App>> apps(@RequestParam(value = "page", defaultValue = "1") Integer page,
                                                         @RequestParam(value = "limit", defaultValue = "50") Integer limit) {
        return ok(grantService.list(SecurityUtils.currentUsername(), null, page, limit));
    }

    @Operation(summary = "Revoke Authorized Application", description = "Its tokens stop working immediately")
    @SuccessApiResponse
    @DoesNotExistApiResponse
    @PreAuthorize(ANY_USER)
    @Audited(value = AuditAction.OAUTH_REVOKE, type = AuditTargetType.APP, target = "#id")
    @DeleteMapping(value = "/user/oauth/app/{id}")
    public ResultVO<Void> revoke(@PathVariable("id") String id) {
        return result(grantService.revoke(SecurityUtils.currentUsername(), id));
    }

    @Operation(summary = "List All Authorized Applications", description = "Applications authorized by any user")
    @SuccessApiResponse
    @PreAuthorize("hasRole('SUPERADMIN')")
    @GetMapping(value = "/superadmin/oauth/app")
    public ResultVO<PageDTO<OAuthGrantService.App>> allApps(@RequestParam(value = "keyword", required = false) String keyword,
                                                            @RequestParam(value = "page", defaultValue = "1") Integer page,
                                                            @RequestParam(value = "limit", defaultValue = "10") Integer limit) {
        return ok(grantService.list(null, keyword, page, limit));
    }

    @Operation(summary = "Revoke Any Authorized Application")
    @SuccessApiResponse
    @DoesNotExistApiResponse
    @PreAuthorize("hasRole('SUPERADMIN')")
    @Audited(value = AuditAction.OAUTH_REVOKE, type = AuditTargetType.APP, target = "#id")
    @DeleteMapping(value = "/superadmin/oauth/app/{id}")
    public ResultVO<Void> revokeAny(@PathVariable("id") String id) {
        return result(grantService.revoke(null, id));
    }

    private static ResultVO<Void> result(boolean done) {
        return done ? ok(null) : new ResultVO<>(ResultStatusCodeConstant.FAILED.getResultCode(), "Failed");
    }

    private static <T> ResultVO<T> ok(T data) {
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success", data);
    }
}
