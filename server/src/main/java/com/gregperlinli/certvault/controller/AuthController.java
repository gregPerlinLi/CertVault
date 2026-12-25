package com.gregperlinli.certvault.controller;

import com.gregperlinli.certvault.audit.AuditAction;
import com.gregperlinli.certvault.audit.AuditEvent;
import com.gregperlinli.certvault.audit.AuditRecorder;
import com.gregperlinli.certvault.audit.AuditTargetType;
import com.gregperlinli.certvault.audit.AuditTargets;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.dto.AccessTokenDTO;
import com.gregperlinli.certvault.domain.dto.LoginDTO;
import com.gregperlinli.certvault.domain.dto.UserProfileDTO;
import com.gregperlinli.certvault.domain.entities.User;
import com.gregperlinli.certvault.domain.exception.LoginException;
import com.gregperlinli.certvault.domain.vo.ResultVO;
import com.gregperlinli.certvault.security.AccessTokenService;
import com.gregperlinli.certvault.security.AuthSessionService;
import com.gregperlinli.certvault.security.CertVaultPrincipal;
import com.gregperlinli.certvault.security.PasskeyService;
import com.gregperlinli.certvault.service.interfaces.IUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

import java.util.Map;

/**
 * Authentication Controller
 * <p>
 * Login issues a short-lived JWT access token (response body) and a rotating refresh token
 * (HttpOnly cookie). Use {@code /refresh} to obtain a new access token.
 *
 * @author gregPerlinLi
 * @version 3.0.0
 * @className {@code AuthController}
 * @date 2025/3/3 20:37
 */
@Tag(name = "Authentication", description = "Authentication API")
@RequestMapping("/api/v1/auth")
@RestController
@Slf4j
public class AuthController {

    @Resource
    AuditRecorder auditRecorder;

    @Resource
    AuditTargets auditTargets;

    @Resource
    IUserService userService;

    @Resource
    AuthSessionService authSessionService;

    @Resource
    AccessTokenService accessTokenService;

    @Resource
    PasskeyService passkeyService;

    /**
     * Login
     *
     * @param loginDTO {@link LoginDTO}
     * @param request  {@link HttpServletRequest}
     * @param response {@link HttpServletResponse}
     * @return {@link ResultVO}
     */
    @Operation(
            summary = "Login",
            description = "Login with username (or email) and password. Returns an access token and sets the refresh token cookie.",
            responses = {
                    @ApiResponse(
                            responseCode = "444",
                            description = "Login Failed",
                            content = @Content(
                                    schema = @Schema(implementation = ResultVO.NullResult.class),
                                    examples = {@ExampleObject(value =
                                            """
                                            {
                                                "code": 444,
                                                "msg": "Login failed, username or password error",
                                                "data": null,
                                                "timestamp": "2025-04-04T09:45:34+08:00"
                                            }
                                            """)}
                            )
                    ),
                    @ApiResponse(
                            responseCode = "200",
                            description = "Login Success",
                            content = @Content(schema = @Schema(implementation = ResultVO.AccessTokenResult.class))
                    )
            }
    )
    @PostMapping(value = "/login")
    public ResultVO<AccessTokenDTO> login(@io.swagger.v3.oas.annotations.parameters.RequestBody(description = "Login entity")
                                          @RequestBody LoginDTO loginDTO,
                                          HttpServletRequest request,
                                          HttpServletResponse response) {
        User user = userService.authenticate(loginDTO.getUsername(), loginDTO.getPassword());
        if ( user == null ) {
            log.warn("Login failed for account: {}", loginDTO.getUsername());
            auditRecorder.loginFailed(loginDTO.getUsername(), "Username or password error", "password");
            return new ResultVO<>(ResultStatusCodeConstant.FAILED.getResultCode(),
                    "Login failed, username or password error");
        }
        AuthSessionService.IssuedTokens tokens = authSessionService.createSession(user, request, "password");
        authSessionService.writeRefreshCookie(response, tokens.refreshToken());
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Login Success",
                toDto(tokens));
    }

    /**
     * Whether passkeys can be used, for the sign-in page
     */
    public record PasskeyInfo(boolean enabled, String rpId) {
    }

    @Operation(summary = "Passkey Availability", description = "Whether passkeys can be used here, and the domain they belong to")
    @GetMapping(value = "/passkey")
    public ResultVO<PasskeyInfo> passkeyInfo() {
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success",
                new PasskeyInfo(passkeyService.rpId() != null, passkeyService.rpId()));
    }

    @Operation(summary = "Start Passkey Login", description = "Options for navigator.credentials.get(), valid for 15 minutes")
    @PostMapping(value = "/passkey/options")
    public ResultVO<Map<String, Object>> passkeyOptions() {
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success", passkeyService.loginOptions());
    }

    @Operation(summary = "Login with a Passkey", description = "The browser's answer to the options, as "
            + "AuthenticationResponseJSON. Returns an access token and sets the refresh token cookie, like a password login.")
    @PostMapping(value = "/passkey/login")
    public ResultVO<AccessTokenDTO> passkeyLogin(@RequestBody JsonNode credential, HttpServletRequest request,
                                                 HttpServletResponse response) {
        User user;
        try {
            user = passkeyService.login(credential);
        } catch ( PasskeyService.PasskeyLoginException e ) {
            // Without a known passkey there is no account to record it for
            if ( e.username() != null ) {
                auditRecorder.loginFailed(e.username(), "Passkey validation failed", "passkey");
            }
            return new ResultVO<>(ResultStatusCodeConstant.FAILED.getResultCode(), e.getMessage());
        }
        AuthSessionService.IssuedTokens tokens = authSessionService.createSession(user, request, "passkey");
        authSessionService.writeRefreshCookie(response, tokens.refreshToken());
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Login Success", toDto(tokens));
    }

    /**
     * Refresh the access token
     *
     * @param request  {@link HttpServletRequest}
     * @param response {@link HttpServletResponse}
     * @return {@link ResultVO}
     */
    @Operation(
            summary = "Refresh",
            description = "Exchange the refresh token cookie for a new access token. The refresh token is rotated.",
            responses = {
                    @ApiResponse(
                            responseCode = "200",
                            description = "Refresh Success",
                            content = @Content(schema = @Schema(implementation = ResultVO.AccessTokenResult.class))
                    ),
                    @ApiResponse(
                            responseCode = "401",
                            description = "No valid refresh token",
                            content = @Content(schema = @Schema(implementation = ResultVO.NullResult.class))
                    )
            }
    )
    @PostMapping(value = "/refresh")
    public ResultVO<AccessTokenDTO> refresh(HttpServletRequest request, HttpServletResponse response) {
        AuthSessionService.IssuedTokens tokens;
        try {
            tokens = authSessionService.refresh(authSessionService.readRefreshCookie(request));
        } catch ( LoginException e ) {
            authSessionService.clearRefreshCookie(response);
            throw e;
        }
        if ( tokens.refreshToken() != null ) {
            authSessionService.writeRefreshCookie(response, tokens.refreshToken());
        }
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Refresh Success", toDto(tokens));
    }

    /**
     * Logout
     *
     * @param request  {@link HttpServletRequest}
     * @param response {@link HttpServletResponse}
     * @return {@link ResultVO}
     */
    @Operation(
            summary = "Logout",
            description = "End the current session. Accepts either the access token or the refresh token cookie.",
            responses = {
                    @ApiResponse(
                            responseCode = "200",
                            description = "Logout Success",
                            content = @Content(
                                    schema = @Schema(implementation = ResultVO.NullResult.class),
                                    examples = {@ExampleObject(value =
                                            """
                                            {
                                                "code": 200,
                                                "msg": "Logout Success",
                                                "data": null,
                                                "timestamp": "2025-04-04T09:45:34+08:00"
                                            }
                                            """
                                    )}
                            )
                    )
            }
    )
    @DeleteMapping(value = "/logout")
    public ResultVO<Void> logout(HttpServletRequest request, HttpServletResponse response) {
        String sessionId = null;
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if ( authentication != null && authentication.getPrincipal() instanceof CertVaultPrincipal principal ) {
            sessionId = principal.sessionId();
        }
        if ( sessionId == null ) {
            sessionId = authSessionService.findSession(authSessionService.readRefreshCookie(request));
        }
        if ( sessionId != null ) {
            AuditEvent.Actor actor = auditTargets.sessionActor(sessionId);
            if ( actor != null ) {
                auditRecorder.record(AuditEvent.of(AuditAction.LOGOUT)
                        .actor(actor)
                        .target(AuditTargetType.SESSION, sessionId, null)
                        .subject(actor.uid()));
            }
            authSessionService.revokeSession(sessionId);
            log.info("Session logout: {}", sessionId);
        }
        authSessionService.clearRefreshCookie(response);
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Logout Success");
    }

    private AccessTokenDTO toDto(AuthSessionService.IssuedTokens tokens) {
        return new AccessTokenDTO(tokens.accessToken(), accessTokenService.expiresInSeconds(),
                new UserProfileDTO(tokens.user()));
    }

}
