package com.gregperlinli.certvault.controller;

import com.gregperlinli.certvault.annotation.DoesNotExistApiResponse;
import com.gregperlinli.certvault.annotation.NoValidSessionApiResponse;
import com.gregperlinli.certvault.annotation.SuccessApiResponse;
import com.gregperlinli.certvault.audit.AuditAction;
import com.gregperlinli.certvault.audit.AuditTargetType;
import com.gregperlinli.certvault.audit.Audited;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.dto.PageDTO;
import com.gregperlinli.certvault.domain.exception.ParamValidateException;
import com.gregperlinli.certvault.domain.vo.ResultVO;
import com.gregperlinli.certvault.mapper.UserMapper;
import com.gregperlinli.certvault.security.IdentityProof;
import com.gregperlinli.certvault.security.IdentityVerifier;
import com.gregperlinli.certvault.security.OidcProviderService;
import com.gregperlinli.certvault.security.SecurityUtils;
import com.gregperlinli.certvault.service.GroupService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * User groups. Only for superadmins signed in to the web UI, never for API tokens or OAuth applications.
 *
 * @author gregPerlinLi
 * @since 2026-12-31
 */
@Tag(name = "Groups", description = "Groups of users that can grant a role to all members")
@NoValidSessionApiResponse
@PreAuthorize("hasRole('SUPERADMIN')")
@RequestMapping("/api/v1/superadmin/group")
@RestController
public class GroupController {

    @Resource
    GroupService groupService;

    @Resource
    OidcProviderService oidcProviderService;

    @Resource
    IdentityVerifier identityVerifier;

    @Resource
    UserMapper userMapper;

    public record SaveBody(GroupService.Draft group, String password, JsonNode passkey) {
    }

    public record MembersBody(List<String> usernames) {
    }

    @Operation(summary = "List Groups")
    @SuccessApiResponse
    @GetMapping
    public ResultVO<PageDTO<GroupService.View>> list(@RequestParam(value = "keyword", required = false) String keyword,
                                                     @RequestParam(value = "page", defaultValue = "1") int page,
                                                     @RequestParam(value = "limit", defaultValue = "10") int limit) {
        return ok(groupService.list(keyword, page, limit));
    }

    @Operation(summary = "Create a Group", description = "`role` (2 admin, 3 superadmin) is granted to every member; "
            + "leave it out for none. `mappings` are groups of sign-in providers whose members join when they sign in. "
            + "Granting the superadmin role needs the account password or a passkey.")
    @SuccessApiResponse
    @Audited(value = AuditAction.GROUP_CREATE, type = AuditTargetType.GROUP, targetAfter = "#result.data.uuid",
            detail = {"name=#body.group?.name", "role=#body.group?.role",
                    "mappings=#body.group?.mappings?.![provider + ': ' + name]"})
    @PostMapping
    public ResultVO<GroupService.View> create(@RequestBody SaveBody body) {
        check(null, body);
        return ok(groupService.create(body.group()));
    }

    @Operation(summary = "Change a Group", description = "Members whose role changes are signed out. Granting the "
            + "superadmin role, or linking another group to a group that grants it, needs the account password or a passkey.")
    @SuccessApiResponse
    @DoesNotExistApiResponse
    @Audited(value = AuditAction.GROUP_UPDATE, type = AuditTargetType.GROUP, target = "#uuid",
            detail = {"name=#body.group?.name", "roleBefore=#target?.attrs()['role']", "role=#body.group?.role",
                    "mappings=#body.group?.mappings?.![provider + ': ' + name]"})
    @PutMapping("/{uuid}")
    public ResultVO<GroupService.View> update(@PathVariable("uuid") String uuid, @RequestBody SaveBody body) {
        check(uuid, body);
        return ok(groupService.update(uuid, body.group(), actor()));
    }

    @Operation(summary = "Delete a Group", description = "The members stay, but lose the role they only have through it")
    @SuccessApiResponse
    @DoesNotExistApiResponse
    @Audited(value = AuditAction.GROUP_DELETE, type = AuditTargetType.GROUP, target = "#uuid",
            detail = "role=#target?.attrs()['role']")
    @DeleteMapping("/{uuid}")
    public ResultVO<Void> delete(@PathVariable("uuid") String uuid) {
        groupService.delete(uuid, actor());
        return ok(null);
    }

    @Operation(summary = "List Members of a Group", description = "`manual`: added here; `providers`: where the "
            + "membership comes from otherwise")
    @SuccessApiResponse
    @DoesNotExistApiResponse
    @GetMapping("/{uuid}/member")
    public ResultVO<PageDTO<GroupService.Member>> members(@PathVariable("uuid") String uuid,
                                                          @RequestParam(value = "keyword", required = false) String keyword,
                                                          @RequestParam(value = "page", defaultValue = "1") int page,
                                                          @RequestParam(value = "limit", defaultValue = "10") int limit) {
        return ok(groupService.members(uuid, keyword, page, limit));
    }

    @Operation(summary = "Add Members to a Group", description = "Users whose role changes are signed out")
    @SuccessApiResponse
    @DoesNotExistApiResponse
    @Audited(value = AuditAction.GROUP_MEMBER_ADD, type = AuditTargetType.GROUP, each = "#body.usernames",
            target = "#uuid", subject = "#it", detail = "user=#it")
    @PostMapping("/{uuid}/member")
    public ResultVO<Void> add(@PathVariable("uuid") String uuid, @RequestBody MembersBody body) {
        groupService.addMembers(uuid, body.usernames(), actor());
        return ok(null);
    }

    @Operation(summary = "Remove Members from a Group", description = "Only those added here; members that come from a "
            + "sign-in provider have to leave the group there")
    @SuccessApiResponse
    @DoesNotExistApiResponse
    @Audited(value = AuditAction.GROUP_MEMBER_REMOVE, type = AuditTargetType.GROUP, each = "#body.usernames",
            target = "#uuid", subject = "#it", detail = "user=#it")
    @PostMapping("/{uuid}/member/remove")
    public ResultVO<Void> remove(@PathVariable("uuid") String uuid, @RequestBody MembersBody body) {
        groupService.removeMembers(uuid, body.usernames(), actor());
        return ok(null);
    }

    private void check(String uuid, SaveBody body) {
        if ( body.group() != null && body.group().mappings() != null ) {
            Set<String> known = oidcProviderService.list().stream().map(OidcProviderService.View::id)
                    .collect(Collectors.toSet());
            if ( body.group().mappings().stream().anyMatch(m -> m == null || !known.contains(m.provider())) ) {
                throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(),
                        "Unknown sign-in provider.");
            }
        }
        if ( groupService.needsConfirmation(uuid, body.group()) ) {
            identityVerifier.verify(userMapper.selectById(actor()), new IdentityProof(body.password(), body.passkey()));
        }
    }

    private static Integer actor() {
        return SecurityUtils.currentPrincipal().uid();
    }

    private static <T> ResultVO<T> ok(T data) {
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success", data);
    }
}
