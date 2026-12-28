package com.gregperlinli.certvault.controller;

import com.gregperlinli.certvault.annotation.OidcDisabledApiResponse;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.dto.OidcProviderDTO;
import com.gregperlinli.certvault.domain.vo.ResultVO;
import com.gregperlinli.certvault.security.OidcProviderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * OpenID Connect AuthController
 *
 * @author gregPerlinLi
 * @version 1.0.0
 * @className {@code OidcAuthController}
 * @date 2025/3/28 12:32
 */
@Tag(name = "OpenID Connect", description = "OpenID Connect Integration API")
@RequestMapping("/api/v1/auth/oauth")
@RestController
@Slf4j
public class OidcAuthController {

    @Resource
    OidcProviderService oidcProviderService;

    /**
     * Get OIDC provider
     *
     * @return {@link ResultVO}
     */
    @Operation(
            summary = "OIDC provider",
            description = "Get OIDC is Enabled",
            responses = {
                    @ApiResponse(
                            responseCode = "200",
                            description = "OIDC Enabled",
                            content = @Content(
                                    schema = @Schema(implementation = ResultVO.OidcProviderListResult.class),
                                    examples = {@ExampleObject(value =
                                            """
                                            {
                                                "code": 200,
                                                "msg": "OIDC Enabled",
                                                "data": [
                                                    {
                                                        "provider": "oidc",
                                                        "displayName": "OpenID Connect",
                                                        "logo": "data:image/svg+xml;base64,PD94bWwgdmVyc2lvbj0iMS4wIiA/PjwhRE9DVFlQRSBzdmcgIFBVQkxJQyAnLS8vVzNDLy9EVEQgU1ZHIDEuMS8vRU4nICAnaHR0cDovL3d3dy53My5vcmcvR3JhcGhpY3MvU1ZHLzEuMS9EVEQvc3ZnMTEuZHRkJz48c3ZnIGhlaWdodD0iNTEycHgiIHN0eWxlPSJlbmFibGUtYmFja2dyb3VuZDpuZXcgMCAwIDUxMiA1MTI7IiB2ZXJzaW9uPSIxLjEiIHZpZXdCb3g9IjAgMCA1MTIgNTEyIiB3aWR0aD0iNTEycHgiIHhtbDpzcGFjZT0icHJlc2VydmUiIHhtbG5zPSJodHRwOi8vd3d3LnczLm9yZy8yMDAwL3N2ZyIgeG1sbnM6eGxpbms9Imh0dHA6Ly93d3cudzMub3JnLzE5OTkveGxpbmsiPjxnIGlkPSJfeDMyXzM5LW9wZW5pZCI+PGc+PHBhdGggZD0iTTIzNC44NDksNDE5djYuNjIzYy03OS4yNjgtOS45NTgtMTM5LjMzNC01My4zOTMtMTM5LjMzNC0xMDUuNzU3ICAgIGMwLTM5LjMxMywzMy44NzMtNzMuNTk1LDg0LjQ4NS05Mi41MTFMMTc4LjAyMywxODBDODguODkyLDIwMi40OTcsMjYuMDAxLDI1Ni42MDcsMjYuMDAxLDMxOS44NjYgICAgYzAsNzYuMjg4LDkwLjg3MSwxMzkuMTI4LDIwOC45NSwxNDkuNzA1bDAuMDE4LTAuMDA5VjQxOUgyMzQuODQ5eiIgc3R5bGU9ImZpbGw6I0IyQjJCMjsiLz48cG9seWdvbiBwb2ludHM9IjMwNC43NzIsNDM2LjcxMyAzMDQuNjcsNDM2LjcxMyAzMDQuNjcsMjIxLjY2NyAzMDQuNjcsMjEzLjY2NyAzMDQuNjcsNDIuNDI5ICAgICAyMzQuODQ5LDc4LjI1IDIzNC44NDksMjIxLjY2NyAyMzQuOTY5LDIyMS42NjcgMjM0Ljk2OSw0NjkuNTYzICAgIiBzdHlsZT0iZmlsbDojRjc5MzFFOyIvPjxwYXRoIGQ9Ik00ODUuOTk5LDI5MS45MzhsLTkuNDQ2LTEwMC4xMTRsLTM1LjkzOCwyMC4zMzFDNDE1LjA4NywxOTYuNjQ5LDM4Mi41LDE3Ny41LDM0MCwxNzcuMjYxICAgIGwwLjAwMiwzNi40MDZ2Ny40OThjMy41MDIsMC45NjgsNi45MjMsMi4wMjQsMTAuMzAxLDMuMTI1YzE0LjE0NSw0LjYxMSwyNy4xNzYsMTAuMzUyLDM4LjY2NiwxNy4xMjhsLTM3Ljc4NiwyMS4yNTQgICAgTDQ4NS45OTksMjkxLjkzOHoiIHN0eWxlPSJmaWxsOiNCMkIyQjI7Ii8+PC9nPjwvZz48ZyBpZD0iTGF5ZXJfMSIvPjwvc3ZnPg=="
                                                    }
                                                ],
                                                "timestamp": "2025-03-29T00:59:00.06971"
                                            }
                                            """
                                    )}
                            )
                    )
            }
    )
    @OidcDisabledApiResponse
    @GetMapping(value = "/provider")
    public ResultVO<List<OidcProviderDTO>> getOidcProvider() {
        if ( oidcProviderService.available() ) {
            return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "OIDC Enabled", oidcProviderService.login());
        } else {
            return new ResultVO<>(ResultStatusCodeConstant.NOT_FIND.getResultCode(), "OIDC Disabled");
        }
    }

    /**
     * OIDC Login
     *
     * @param response {@link HttpServletResponse}
     * @return {@link ResultVO}
     * @throws Exception if an error occurs during the OIDC login process
     */
    @Operation(
            summary = "OIDC Login",
            description = "Redirect to OpenID Connect IdP Login",
            responses = {
                    @ApiResponse(
                            responseCode = "302",
                            description = "Redirect to OIDC Login Page",
                            content = @Content(
                                    schema = @Schema(implementation = ResultVO.NullResult.class),
                                    examples = {@ExampleObject(value =
                                            """
                                            {
                                                "code": 302,
                                                "msg": "Redirect to OIDC Login Page",
                                                "data": null,
                                                "timestamp": "2025-03-29T00:59:00.06971"
                                            }
                                            """
                                    )}
                            )
                    )
            }
    )
    @OidcDisabledApiResponse
    @GetMapping(value = {"/login/{provider}", "/login"})
    public ResultVO<Void> login(@Parameter(name = "provider", description = "OIDC provider")
                                    @PathVariable(value = "provider", required = false) String provider,
                                HttpServletResponse response) throws Exception {
        // 这里直接重定向到 Spring Security 的 OAuth2 登录页面
        if ( !oidcProviderService.available() ) {
            return new ResultVO<>(ResultStatusCodeConstant.NOT_FIND.getResultCode(), "OIDC Disabled");
        }
        if ( provider == null ) {
            provider = "oidc";
        }
        if ( !provider.matches("[A-Za-z0-9_-]{1,64}") || oidcProviderService.findByRegistrationId(provider) == null ) {
            return new ResultVO<>(ResultStatusCodeConstant.NOT_FIND.getResultCode(), "Unknown OIDC provider");
        }
        response.sendRedirect("/oauth2/authorization/" + provider);
        return new ResultVO<>(ResultStatusCodeConstant.REDIRECT.getResultCode(), "Redirect to OIDC Login Page");
    }

}
