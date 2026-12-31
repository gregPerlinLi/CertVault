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
import com.gregperlinli.certvault.security.OidcProviderService;
import com.gregperlinli.certvault.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

import java.util.List;

/**
 * Sign-in providers. Whoever controls one can sign in as any account with a matching email address, so changes need
 * a superadmin signed in to the web UI and a confirmation.
 *
 * @author gregPerlinLi
 * @since 2026-12-25
 */
@Tag(name = "OIDC Providers", description = "Sign-in providers managed in the web UI")
@NoValidSessionApiResponse
@PreAuthorize("hasRole('SUPERADMIN')")
@RequestMapping("/api/v1/superadmin/oidc")
@RestController
public class OidcProviderController {

    @Resource
    OidcProviderService oidcProviderService;

    @Resource
    IdentityVerifier identityVerifier;

    @Resource
    UserMapper userMapper;

    public record SaveBody(boolean create, OidcProviderService.Draft provider, String password, JsonNode passkey) {
    }

    public record DiscoverBody(String issuer) {
    }

    @Operation(summary = "List Sign-in Providers", description = "Those of the environment and those managed here, without client secrets")
    @SuccessApiResponse
    @GetMapping
    public ResultVO<List<OidcProviderService.View>> list() {
        return ok(oidcProviderService.list());
    }

    @Operation(summary = "Read Issuer Configuration", description = "Endpoints from the issuer's /.well-known/openid-configuration")
    @SuccessApiResponse
    @PostMapping("/discover")
    public ResultVO<OidcProviderService.Discovery> discover(@RequestBody DiscoverBody body) {
        return ok(oidcProviderService.discover(body.issuer()));
    }

    @Operation(summary = "Save a Sign-in Provider", description = "Adds or changes a provider. Saving one of the "
            + "environment replaces it. Leave out `clientSecret` to keep the current one. Needs the account password or a passkey.")
    @SuccessApiResponse
    @Audited(value = AuditAction.OIDC_PROVIDER_SAVE, detail = {"provider=#id", "created=#body.create",
            "enabled=#body.provider?.enabled", "clientId=#body.provider?.clientId", "issuer=#body.provider?.issuer",
            "tokenUri=#body.provider?.tokenUri", "newSecret=#body.provider?.clientSecret != null",
            "groupSync=#body.provider?.groupSync", "groupClaim=#body.provider?.groupClaim",
            "groupAutoCreate=#body.provider?.groupAutoCreate",
            "confirm=T(com.gregperlinli.certvault.security.IdentityProof).method(#body.passkey)"})
    @PutMapping("/{id}")
    public ResultVO<OidcProviderService.View> save(@PathVariable("id") String id, @RequestBody SaveBody body) {
        verify(new IdentityProof(body.password(), body.passkey()));
        return ok(oidcProviderService.save(id, body.create(), body.provider(), SecurityUtils.currentUsername(),
                SecurityUtils.currentPrincipal().uid()));
    }

    @Operation(summary = "Delete a Sign-in Provider", description = "Or go back to the one of the environment it replaces. "
            + "Needs the account password or a passkey.")
    @SuccessApiResponse
    @Audited(value = AuditAction.OIDC_PROVIDER_DELETE, detail = {"provider=#id",
            "confirm=T(com.gregperlinli.certvault.security.IdentityProof).method(#proof.passkey)"})
    @PostMapping("/{id}/delete")
    public ResultVO<Void> remove(@PathVariable("id") String id, @RequestBody IdentityProof proof) {
        verify(proof);
        oidcProviderService.remove(id, SecurityUtils.currentPrincipal().uid());
        return ok(null);
    }

    private void verify(IdentityProof proof) {
        identityVerifier.verify(userMapper.selectById(SecurityUtils.currentPrincipal().uid()), proof);
    }

    private static <T> ResultVO<T> ok(T data) {
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success", data);
    }
}
