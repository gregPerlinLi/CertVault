package com.gregperlinli.certvault.controller;

import com.gregperlinli.certvault.annotation.DoesNotExistApiResponse;
import com.gregperlinli.certvault.annotation.NoValidSessionApiResponse;
import com.gregperlinli.certvault.annotation.SuccessApiResponse;
import com.gregperlinli.certvault.audit.AuditAction;
import com.gregperlinli.certvault.audit.AuditTargetType;
import com.gregperlinli.certvault.audit.Audited;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.vo.ResultVO;
import com.gregperlinli.certvault.security.SecurityUtils;
import com.gregperlinli.certvault.service.PrivkeyTicketService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * One-time private key download links, handed to AI clients (MCP) instead of private keys.
 * Redeeming one needs an interactive sign-in as the user the link was made for.
 *
 * @author gregPerlinLi
 * @since 2026-12-22
 */
@Tag(name = "Private Key Link", description = "One-time private key download links created through MCP")
@NoValidSessionApiResponse
@RequestMapping("/api/v1/user/privkey-link")
@RestController
public class PrivkeyLinkController {

    @Resource
    PrivkeyTicketService privkeyTicketService;

    @Operation(summary = "Inspect a Private Key Link",
            description = "The certificate a one-time link unlocks, without using it up. Only the user the link was "
                    + "made for, signed in, can see it.")
    @SuccessApiResponse
    @DoesNotExistApiResponse
    @PreAuthorize("hasAnyRole('USER', 'ADMIN', 'SUPERADMIN')")
    @GetMapping(value = "/{ticket}")
    public ResultVO<PrivkeyTicketService.Info> inspect(@Parameter(description = "Ticket from the link") @PathVariable("ticket") String ticket) {
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success",
                privkeyTicketService.inspect(SecurityUtils.currentUsername(), ticket));
    }

    @Operation(summary = "Redeem a Private Key Link",
            description = "Use the link up and return the private key (Base64 of the PEM) with the certificate UUID. "
                    + "The link works once; the web UI converts the key to the chosen format.")
    @SuccessApiResponse
    @DoesNotExistApiResponse
    @Audited(value = AuditAction.SSL_PRIVKEY_EXPORT, type = AuditTargetType.SSL,
            targetAfter = "#result.data?.certUuid", required = true, detail = "via='link'")
    @PreAuthorize("hasAnyRole('USER', 'ADMIN', 'SUPERADMIN')")
    @PostMapping(value = "/{ticket}")
    public ResultVO<PrivkeyTicketService.Redeemed> redeem(@Parameter(description = "Ticket from the link") @PathVariable("ticket") String ticket)
            throws Exception {
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success",
                privkeyTicketService.redeem(SecurityUtils.currentUsername(), ticket));
    }
}
