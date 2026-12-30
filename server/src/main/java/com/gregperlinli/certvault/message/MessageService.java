package com.gregperlinli.certvault.message;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.dto.PageDTO;
import com.gregperlinli.certvault.domain.entities.User;
import com.gregperlinli.certvault.domain.entities.UserMessage;
import com.gregperlinli.certvault.domain.exception.ParamValidateException;
import com.gregperlinli.certvault.mapper.UserMapper;
import com.gregperlinli.certvault.mapper.UserMessageMapper;
import com.gregperlinli.certvault.security.CertVaultPrincipal;
import com.gregperlinli.certvault.service.CliRequestService;
import com.gregperlinli.certvault.service.CrossSignService;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * The inbox of a user, and announcements
 *
 * @author gregPerlinLi
 * @since 2026-12-30
 */
@Service
public class MessageService {

    static final int TITLE_MAX = 100;
    static final int BODY_MAX = 2000;

    private static final JsonMapper JSON = JsonMapper.shared();

    @Resource
    UserMessageMapper messageMapper;

    @Resource
    UserMapper userMapper;

    @Resource
    MessageStore store;

    @Resource
    CliRequestService cliRequestService;

    @Resource
    CrossSignService crossSignService;

    /**
     * @param refId  request, certificate, CA, token or announcement it is about
     * @param data   values for the text
     * @param status of the request it is about, as it is now; null for others
     */
    public record View(String uuid, MessageKind kind, MessageKind.Category category, String refId,
                       Map<String, Object> data, String status, LocalDateTime createdAt, boolean read) {
    }

    public PageDTO<View> list(CertVaultPrincipal user, boolean unread, MessageKind.Category category, int page, int limit) {
        Page<UserMessage> result = messageMapper.selectPage(new Page<>(Math.max(1, page), Math.clamp(limit, 1, 100)),
                new QueryWrapper<UserMessage>().eq("uid", user.uid()).isNull(unread, "read_at")
                        .in(category != null, "kind", category == null ? List.of() : MessageKind.of(category))
                        .orderByDesc("created_at", "id"));
        return new PageDTO<>(result.getTotal(), views(user, result.getRecords()));
    }

    public long unread(CertVaultPrincipal user) {
        return messageMapper.selectCount(new QueryWrapper<UserMessage>().eq("uid", user.uid()).isNull("read_at"));
    }

    /**
     * @param uuids null for all
     * @return how many are still unread
     */
    public long read(CertVaultPrincipal user, List<String> uuids) {
        if ( uuids == null || !uuids.isEmpty() ) {
            messageMapper.update(null, new UpdateWrapper<UserMessage>().eq("uid", user.uid()).isNull("read_at")
                    .in(uuids != null, "uuid", uuids == null ? List.of() : uuids).set("read_at", MessageStore.now()));
        }
        return unread(user);
    }

    /** @return how many are still unread */
    public long delete(CertVaultPrincipal user, String uuid) {
        messageMapper.delete(new QueryWrapper<UserMessage>().eq("uid", user.uid()).eq("uuid", uuid));
        return unread(user);
    }

    /**
     * Send a message to every user
     *
     * @return UUID of the announcement
     */
    @Transactional(rollbackFor = Exception.class)
    public String announce(CertVaultPrincipal sender, String title, String body) {
        String t = title == null ? "" : title.strip();
        String b = body == null ? "" : body.strip();
        if ( t.isEmpty() || t.length() > TITLE_MAX || b.length() > BODY_MAX ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(),
                    "An announcement needs a title of up to " + TITLE_MAX + " characters, and its text may have up to "
                            + BODY_MAX + ".");
        }
        String uuid = UUID.randomUUID().toString();
        List<Integer> everyone = userMapper.selectList(new QueryWrapper<User>().select("id").eq("deleted", false))
                .stream().map(User::getId).toList();
        store.post(everyone, MessageKind.ANNOUNCEMENT, uuid,
                Map.of("title", t, "body", b, "by", sender.username()));
        messageMapper.update(null, new UpdateWrapper<UserMessage>().eq("uid", sender.uid()).eq("ref_id", uuid)
                .set("read_at", MessageStore.now()));
        return uuid;
    }

    /** Remove an announcement from every inbox */
    public void withdraw(String uuid) {
        if ( !store.withdraw(MessageKind.ANNOUNCEMENT, uuid) ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(),
                    "The announcement does not exist.");
        }
    }

    private List<View> views(CertVaultPrincipal user, List<UserMessage> rows) {
        Map<String, CliRequestService.View> cli = cliRequestService.byUuid(user.uid(), refs(rows, List.of(MessageKind.CLI_REQUEST)));
        Map<String, String> cross = crossSignService.statuses(refs(rows, List.of(MessageKind.CROSS_REQUEST,
                MessageKind.CROSS_APPROVED, MessageKind.CROSS_REJECTED)));
        return rows.stream().map(m -> {
            MessageKind kind = MessageKind.valueOf(m.getKind());
            Map<String, Object> data = data(m);
            String status = cross.get(m.getRefId());
            CliRequestService.View request = kind == MessageKind.CLI_REQUEST ? cli.get(m.getRefId()) : null;
            if ( request != null ) {
                status = request.status();
                data.put("names", request.certificates().stream()
                        .map(c -> c.comment() == null || c.comment().isBlank() ? c.uuid() : c.comment()).toList());
                data.put("host", request.hostName());
                data.put("code", request.code());
            }
            return new View(m.getUuid(), kind, kind.getCategory(), m.getRefId(), data, status, m.getCreatedAt(),
                    m.getReadAt() != null);
        }).toList();
    }

    private static Set<String> refs(List<UserMessage> rows, List<MessageKind> kinds) {
        return rows.stream().filter(m -> kinds.contains(MessageKind.valueOf(m.getKind()))).map(UserMessage::getRefId)
                .collect(Collectors.toSet());
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> data(UserMessage m) {
        return m.getData() == null ? new LinkedHashMap<>() : new LinkedHashMap<>(JSON.readValue(m.getData(), Map.class));
    }
}
