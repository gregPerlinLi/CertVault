package com.gregperlinli.certvault.message;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.gregperlinli.certvault.domain.entities.User;
import com.gregperlinli.certvault.domain.entities.UserMessage;
import com.gregperlinli.certvault.mapper.UserMapper;
import com.gregperlinli.certvault.mapper.UserMessageMapper;
import com.gregperlinli.certvault.utils.SchedulerLock;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Puts messages into the inboxes of users, and settles them when there is nothing left to do
 *
 * @author gregPerlinLi
 * @since 2026-12-30
 */
@Component
@Slf4j
public class MessageStore {

    static final int KEEP_DAYS = 90;

    private static final JsonMapper JSON = JsonMapper.shared();

    @Resource
    UserMessageMapper messageMapper;

    @Resource
    UserMapper userMapper;

    @Resource
    SchedulerLock schedulerLock;

    /**
     * @param uids  recipients; deleted users get nothing
     * @param refId what it is about
     * @param data  values for the text; null values are left out
     */
    public void post(Collection<Integer> uids, MessageKind kind, String refId, Map<String, Object> data) {
        List<UserMessage> messages = existing(uids).stream().map(uid -> message(uid, kind, refId, data)).toList();
        if ( !messages.isEmpty() ) {
            messageMapper.insert(messages);
        }
    }

    /** Like {@link #post}, but at most once per key */
    void postOnce(Integer uid, MessageKind kind, String refId, Map<String, Object> data, String key) {
        if ( existing(List.of(uid)).isEmpty() || messageMapper.exists(new QueryWrapper<UserMessage>()
                .eq("uid", uid).eq("dedupe_key", key)) ) {
            return;
        }
        try {
            messageMapper.insert(message(uid, kind, refId, data).setDedupeKey(key));
        } catch ( DataIntegrityViolationException e ) {
            log.debug("Message {} already sent", key);
        }
    }

    /** Mark messages as read for everyone: answered, or no longer true */
    public void settle(String refId, MessageKind... kinds) {
        messageMapper.update(null, new UpdateWrapper<UserMessage>().eq("ref_id", refId)
                .in("kind", Arrays.stream(kinds).map(Enum::name).toList()).isNull("read_at").set("read_at", now()));
    }

    /** @return whether there was one */
    boolean withdraw(MessageKind kind, String refId) {
        return messageMapper.delete(new QueryWrapper<UserMessage>().eq("kind", kind.name()).eq("ref_id", refId)) > 0;
    }

    public void deleteBefore(MessageKind kind, LocalDateTime cutoff) {
        messageMapper.delete(new QueryWrapper<UserMessage>().eq("kind", kind.name()).lt("created_at", cutoff));
    }

    @Scheduled(cron = "0 40 3 * * *")
    public void cleanup() {
        schedulerLock.runExclusively("message-cleanup", Duration.ofMinutes(30), () -> {
            int n = messageMapper.delete(new QueryWrapper<UserMessage>().lt("created_at", now().minusDays(KEEP_DAYS)));
            if ( n > 0 ) {
                log.info("Deleted {} old messages", n);
            }
        });
    }

    private List<Integer> existing(Collection<Integer> uids) {
        List<Integer> ids = uids.stream().filter(java.util.Objects::nonNull).distinct().toList();
        return ids.isEmpty() ? List.of() : userMapper.selectList(new QueryWrapper<User>().select("id")
                .in("id", ids).eq("deleted", false)).stream().map(User::getId).toList();
    }

    private static UserMessage message(Integer uid, MessageKind kind, String refId, Map<String, Object> data) {
        Map<String, Object> values = new java.util.LinkedHashMap<>(data);
        values.values().removeIf(java.util.Objects::isNull);
        return new UserMessage().setUuid(UUID.randomUUID().toString()).setUid(uid).setKind(kind.name()).setRefId(refId)
                .setData(values.isEmpty() ? null : JSON.writeValueAsString(values)).setCreatedAt(now());
    }

    static LocalDateTime now() {
        return LocalDateTime.now().truncatedTo(ChronoUnit.MILLIS);
    }
}
