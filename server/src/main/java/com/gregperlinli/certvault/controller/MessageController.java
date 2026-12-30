package com.gregperlinli.certvault.controller;

import com.gregperlinli.certvault.annotation.DoesNotExistApiResponse;
import com.gregperlinli.certvault.annotation.NoValidSessionApiResponse;
import com.gregperlinli.certvault.annotation.SuccessApiResponse;
import com.gregperlinli.certvault.audit.AuditAction;
import com.gregperlinli.certvault.audit.Audited;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.dto.PageDTO;
import com.gregperlinli.certvault.domain.vo.ResultVO;
import com.gregperlinli.certvault.message.MessageKind;
import com.gregperlinli.certvault.message.MessageService;
import com.gregperlinli.certvault.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Messages of the current user, and announcements of superadmins. Only with an interactive login.
 *
 * @author gregPerlinLi
 * @since 2026-12-30
 */
@Tag(name = "Messages", description = "Notices about requests, expiry reminders, account and CA changes, announcements")
@NoValidSessionApiResponse
@RequestMapping("/api/v1")
@RestController
public class MessageController {

    @Resource
    MessageService messageService;

    /** @param uuids null for all messages */
    public record ReadBody(List<String> uuids) {
    }

    public record AnnouncementBody(String title, String body) {
    }

    @Operation(summary = "List Messages", description = "Messages of the current user, newest first. `kind` and `data` "
            + "say what it is about; `status` is the present state of the request in question. Kept for 90 days.")
    @SuccessApiResponse
    @PreAuthorize("hasAnyRole('USER', 'ADMIN', 'SUPERADMIN')")
    @GetMapping("/user/message")
    public ResultVO<PageDTO<MessageService.View>> list(
            @Parameter(description = "Only unread ones") @RequestParam(value = "unread", defaultValue = "false") boolean unread,
            @RequestParam(value = "category", required = false) MessageKind.Category category,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "limit", defaultValue = "10") int limit) {
        return ok(messageService.list(SecurityUtils.currentPrincipal(), unread, category, page, limit));
    }

    @Operation(summary = "Count Unread Messages")
    @SuccessApiResponse
    @PreAuthorize("hasAnyRole('USER', 'ADMIN', 'SUPERADMIN')")
    @GetMapping("/user/message/unread")
    public ResultVO<Long> unread() {
        return ok(messageService.unread(SecurityUtils.currentPrincipal()));
    }

    @Operation(summary = "Mark Messages as Read", description = "Those in `uuids`, or all without it. Returns how many "
            + "are still unread.")
    @SuccessApiResponse
    @PreAuthorize("hasAnyRole('USER', 'ADMIN', 'SUPERADMIN')")
    @PostMapping("/user/message/read")
    public ResultVO<Long> read(@RequestBody ReadBody body) {
        return ok(messageService.read(SecurityUtils.currentPrincipal(), body.uuids()));
    }

    @Operation(summary = "Delete a Message", description = "The request it is about is not affected. Returns how many "
            + "are still unread.")
    @SuccessApiResponse
    @PreAuthorize("hasAnyRole('USER', 'ADMIN', 'SUPERADMIN')")
    @DeleteMapping("/user/message/{uuid}")
    public ResultVO<Long> delete(@PathVariable("uuid") String uuid) {
        return ok(messageService.delete(SecurityUtils.currentPrincipal(), uuid));
    }

    @Operation(summary = "Send an Announcement", description = "A message to every user. Returns its UUID.")
    @SuccessApiResponse
    @PreAuthorize("hasRole('SUPERADMIN')")
    @Audited(value = AuditAction.ANNOUNCEMENT_SEND, detail = {"title=#body.title", "announcement=#result.data"})
    @PostMapping("/superadmin/announcement")
    public ResultVO<String> announce(@RequestBody AnnouncementBody body) {
        return ok(messageService.announce(SecurityUtils.currentPrincipal(), body.title(), body.body()));
    }

    @Operation(summary = "Withdraw an Announcement", description = "Removes it from the messages of every user")
    @SuccessApiResponse
    @DoesNotExistApiResponse
    @PreAuthorize("hasRole('SUPERADMIN')")
    @Audited(value = AuditAction.ANNOUNCEMENT_WITHDRAW, detail = "announcement=#uuid")
    @DeleteMapping("/superadmin/announcement/{uuid}")
    public ResultVO<Void> withdraw(@PathVariable("uuid") String uuid) {
        messageService.withdraw(uuid);
        return ok(null);
    }

    private static <T> ResultVO<T> ok(T data) {
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success", data);
    }
}
