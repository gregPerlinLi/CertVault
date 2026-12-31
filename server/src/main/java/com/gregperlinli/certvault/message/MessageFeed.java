package com.gregperlinli.certvault.message;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gregperlinli.certvault.audit.AuditEvent;
import com.gregperlinli.certvault.audit.AuditTargetType;
import com.gregperlinli.certvault.domain.entities.AuditLog;
import com.gregperlinli.certvault.domain.entities.Ca;
import com.gregperlinli.certvault.domain.entities.CaBinding;
import com.gregperlinli.certvault.domain.entities.Certificate;
import com.gregperlinli.certvault.domain.entities.User;
import com.gregperlinli.certvault.mapper.CaBindingMapper;
import com.gregperlinli.certvault.mapper.CaMapper;
import com.gregperlinli.certvault.mapper.CertificateMapper;
import com.gregperlinli.certvault.mapper.UserMapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.*;

/**
 * Tells users what happened to their account and to the CAs they use. Fed with everything that is audited, so no
 * way of doing it is forgotten.
 *
 * @author gregPerlinLi
 * @since 2026-12-30
 */
@Component
@Slf4j
public class MessageFeed {

    @Resource
    MessageStore store;

    @Resource
    CaMapper caMapper;

    @Resource
    CaBindingMapper caBindingMapper;

    @Resource
    CertificateMapper certificateMapper;

    @Resource
    UserMapper userMapper;

    /** Never fails */
    public void accept(AuditEvent event, AuditLog entry) {
        try {
            handle(event, entry);
        } catch ( Exception e ) {
            log.error("Failed to write the messages about {}: {}", entry.getAction(), e.getMessage(), e);
        }
    }

    private void handle(AuditEvent event, AuditLog entry) {
        String ref = event.getTargetId();
        switch ( event.getAction() ) {
            // Recorded as a failure: the refresh was refused and the session ended
            case REFRESH_REUSE -> account(event, entry, MessageKind.SESSION_REUSED, Map.of());
            case OAUTH_REUSE -> account(event, entry, MessageKind.APP_REUSED, name(event));
            default -> {
                if ( event.isSuccess() ) {
                    done(event, entry, ref);
                }
            }
        }
    }

    private void done(AuditEvent event, AuditLog entry, String ref) {
        Map<String, Object> detail = event.getDetail();
        switch ( event.getAction() ) {
            case PASSWORD_CHANGE -> account(event, entry, MessageKind.PASSWORD_CHANGED, Map.of());
            case USER_PASSWORD_RESET -> account(event, entry, MessageKind.PASSWORD_RESET,
                    Map.of("passkeys", removesPasskeys(detail)));
            case USER_UPDATE -> {
                if ( removesPasskeys(detail) ) {
                    account(event, entry, MessageKind.PASSKEY_REMOVED, Map.of());
                }
            }
            case PASSKEY_ADD -> account(event, entry, MessageKind.PASSKEY_ADDED, detail);
            case PASSKEY_REMOVE -> account(event, entry, MessageKind.PASSKEY_REMOVED, detail);
            case USER_ROLE_CHANGE -> {
                // The own role was set, but a group may grant a higher one
                User user = userMapper.selectById(event.getSubjectUid());
                if ( user != null && !String.valueOf(detail.get("from")).equals(String.valueOf(user.getRole())) ) {
                    account(event, entry, MessageKind.ROLE_CHANGED, Map.of("from", detail.get("from"), "to", user.getRole()));
                }
            }
            case OAUTH_AUTHORIZE -> account(event, entry, MessageKind.APP_AUTHORIZED, name(event));

            case CA_BIND -> binding(event, entry, MessageKind.CA_BOUND);
            case CA_UNBIND -> binding(event, entry, MessageKind.CA_UNBOUND);
            case CA_AVAILABILITY -> store.post(usersOf(ref, false, entry.getActorUid()),
                    Boolean.TRUE.equals(detail.get("available")) ? MessageKind.CA_ENABLED : MessageKind.CA_DISABLED,
                    ref, by(entry, name(event)));
            case CA_REVOKE -> {
                store.settle(ref, MessageKind.CA_EXPIRING);
                store.post(usersOf(ref, true, entry.getActorUid()), MessageKind.CA_REVOKED, ref, by(entry, name(event)));
            }

            case SSL_RENEW, SSL_REVOKE, SSL_DELETE -> store.settle(ref, MessageKind.SSL_EXPIRING);
            case CA_RENEW, CA_DELETE -> store.settle(ref, MessageKind.CA_EXPIRING);
            case TOKEN_UPDATE, TOKEN_ROTATE, TOKEN_REVOKE -> store.settle(ref, MessageKind.TOKEN_EXPIRING);
            default -> {
                // Nothing to tell
            }
        }
    }

    private void account(AuditEvent event, AuditLog entry, MessageKind kind, Map<String, Object> data) {
        Integer uid = event.getSubjectUid();
        if ( uid == null ) {
            return;
        }
        Map<String, Object> values = by(entry, data);
        if ( uid.equals(entry.getActorUid()) ) {
            // Where it was done; addresses of administrators are not shown to users
            values.put("ip", entry.getIp());
        }
        store.post(List.of(uid), kind, event.getTargetId(), values);
    }

    private void binding(AuditEvent event, AuditLog entry, MessageKind kind) {
        if ( event.getSubjectUid() != null && !event.getSubjectUid().equals(entry.getActorUid()) ) {
            store.post(List.of(event.getSubjectUid()), kind, event.getTargetId(), by(entry, name(event)));
        }
    }

    /**
     * The owner of a CA, users it is bound to and owners of valid certificates it issued
     *
     * @param below   also of the CAs below it: revoking it breaks their certificates too
     * @param without who did it
     */
    private Set<Integer> usersOf(String caUuid, boolean below, Integer without) {
        Set<String> cas = new LinkedHashSet<>(List.of(caUuid));
        for ( List<String> level = List.of(caUuid); below && !level.isEmpty(); ) {
            level = caMapper.selectList(new QueryWrapper<Ca>().select("uuid").in("parent_ca", level)
                    .eq("deleted", false)).stream().map(Ca::getUuid).filter(cas::add).toList();
        }
        Set<Integer> uids = new LinkedHashSet<>();
        caMapper.selectList(new QueryWrapper<Ca>().select("owner").in("uuid", cas)).forEach(c -> uids.add(c.getOwner()));
        caBindingMapper.selectList(new QueryWrapper<CaBinding>().select("uid").in("ca_uuid", cas))
                .forEach(b -> uids.add(b.getUid()));
        certificateMapper.selectList(new QueryWrapper<Certificate>().select("DISTINCT owner").in("ca_uuid", cas)
                .eq("deleted", false).gt("not_after", LocalDateTime.now())).forEach(c -> uids.add(c.getOwner()));
        uids.remove(without);
        return uids;
    }

    private static boolean removesPasskeys(Map<String, Object> detail) {
        return detail.get("fields") instanceof Collection<?> fields && fields.contains("passkeys");
    }

    private static Map<String, Object> name(AuditEvent event) {
        return event.getTargetName() == null ? Map.of() : Map.of("name", event.getTargetName());
    }

    /** With who did it, unless it was the user the event is about */
    private static Map<String, Object> by(AuditLog entry, Map<String, Object> data) {
        Map<String, Object> values = new LinkedHashMap<>(data);
        if ( !Objects.equals(entry.getActorUid(), entry.getSubjectUid())
                || AuditTargetType.CA.name().equals(entry.getTargetType()) ) {
            values.put("by", entry.getActorUsername());
        }
        return values;
    }
}
