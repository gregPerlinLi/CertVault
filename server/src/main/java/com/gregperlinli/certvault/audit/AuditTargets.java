package com.gregperlinli.certvault.audit;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gregperlinli.certvault.domain.entities.*;
import com.gregperlinli.certvault.mapper.*;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * Resolves audit targets (display name snapshot and owner) and users
 *
 * @author gregPerlinLi
 * @since 2026-12-11
 */
@Component
@Slf4j
public class AuditTargets {

    @Resource
    CertificateMapper certificateMapper;

    @Resource
    CaMapper caMapper;

    @Resource
    UserMapper userMapper;

    @Resource
    LoginRecordMapper loginRecordMapper;

    @Resource
    ApiTokenMapper apiTokenMapper;

    @Resource
    UserGroupMapper userGroupMapper;

    @Resource
    com.gregperlinli.certvault.mapper.OAuthAuthorizationMapper oauthAuthorizationMapper;

    /**
     * Resolve a target. Never fails: an unknown object still yields a target with its id.
     *
     * @param type target type
     * @param id   target id
     * @return target, or null when id is null
     */
    public AuditTarget resolve(AuditTargetType type, String id) {
        if ( id == null || id.isBlank() || type == null || type == AuditTargetType.NONE ) {
            return null;
        }
        try {
            return switch ( type ) {
                case SSL -> {
                    Certificate cert = certificateMapper.selectOne(new QueryWrapper<Certificate>()
                            .select("uuid", "owner", "comment").eq("uuid", id), false);
                    yield cert == null ? AuditTarget.of(type, id)
                            : new AuditTarget(type, id, cert.getComment(), cert.getOwner(), Map.of());
                }
                case CA -> {
                    Ca ca = caMapper.selectOne(new QueryWrapper<Ca>()
                            .select("uuid", "owner", "comment").eq("uuid", id), false);
                    yield ca == null ? AuditTarget.of(type, id)
                            : new AuditTarget(type, id, ca.getComment(), ca.getOwner(), Map.of());
                }
                case USER -> {
                    User user = user(id);
                    if ( user == null ) {
                        yield AuditTarget.of(type, id);
                    }
                    Map<String, Object> attrs = new HashMap<>();
                    attrs.put("role", user.getRole());
                    yield new AuditTarget(type, id, user.getDisplayName(), user.getId(), attrs);
                }
                case SESSION -> {
                    LoginRecord record = loginRecordMapper.selectOne(new QueryWrapper<LoginRecord>()
                            .select("uuid", "uid").eq("uuid", id), false);
                    if ( record == null ) {
                        yield AuditTarget.of(type, id);
                    }
                    User owner = userMapper.selectById(record.getUid());
                    yield new AuditTarget(type, id, owner == null ? null : owner.getUsername(), record.getUid(), Map.of());
                }
                case TOKEN -> {
                    ApiToken token = apiTokenMapper.selectOne(new QueryWrapper<ApiToken>()
                            .select("uuid", "uid", "name").eq("uuid", id), false);
                    yield token == null ? AuditTarget.of(type, id)
                            : new AuditTarget(type, id, token.getName(), token.getUid(), Map.of());
                }
                case APP -> {
                    var app = oauthAuthorizationMapper.selectOne(new QueryWrapper<com.gregperlinli.certvault.domain.entities.OAuthAuthorization>()
                            .select("id", "uid", "client_name").eq("id", id), false);
                    yield app == null ? AuditTarget.of(type, id)
                            : new AuditTarget(type, id, app.getClientName(), app.getUid(), Map.of());
                }
                case GROUP -> {
                    UserGroup group = userGroupMapper.selectOne(new QueryWrapper<UserGroup>().eq("uuid", id), false);
                    if ( group == null ) {
                        yield AuditTarget.of(type, id);
                    }
                    Map<String, Object> attrs = new HashMap<>();
                    attrs.put("role", group.getRole());
                    yield new AuditTarget(type, id, group.getName(), null, attrs);
                }
                case NONE -> null;
            };
        } catch ( Exception e ) {
            log.warn("Failed to resolve audit target {} {}: {}", type, id, e.getMessage());
            return AuditTarget.of(type, id);
        }
    }

    /**
     * Find a user (deleted users included) by username
     *
     * @param username username
     * @return user or null
     */
    public User user(String username) {
        if ( username == null || username.isBlank() ) {
            return null;
        }
        return userMapper.selectOne(new QueryWrapper<User>().eq("username", username), false);
    }

    /**
     * Find a user by username or email, as accepted by the login form
     *
     * @param account username or email
     * @return user id or null
     */
    public Integer accountUid(String account) {
        if ( account == null || account.isBlank() ) {
            return null;
        }
        User user = userMapper.selectOne(new QueryWrapper<User>().select("id")
                .eq("username", account).eq("deleted", false), false);
        if ( user == null ) {
            user = userMapper.selectOne(new QueryWrapper<User>().select("id")
                    .eq("email", account).eq("deleted", false), false);
        }
        return user == null ? null : user.getId();
    }

    /**
     * Uid of a username
     *
     * @param username username
     * @return uid or null
     */
    public Integer uid(String username) {
        User user = user(username);
        return user == null ? null : user.getId();
    }

    /**
     * The actor owning a session
     *
     * @param sessionId session UUID
     * @return actor, or null when unknown
     */
    public AuditEvent.Actor sessionActor(String sessionId) {
        if ( sessionId == null ) {
            return null;
        }
        LoginRecord record = loginRecordMapper.selectOne(new QueryWrapper<LoginRecord>()
                .select("uuid", "uid").eq("uuid", sessionId), false);
        if ( record == null ) {
            return null;
        }
        User user = userMapper.selectById(record.getUid());
        return user == null ? null : new AuditEvent.Actor(user.getId(), user.getUsername(), user.getRole(), sessionId);
    }

    /**
     * Name of an API token
     *
     * @param uuid token UUID
     * @return name or null
     */
    public String tokenName(String uuid) {
        if ( uuid == null ) {
            return null;
        }
        ApiToken token = apiTokenMapper.selectOne(new QueryWrapper<ApiToken>().select("name").eq("uuid", uuid), false);
        return token == null ? null : token.getName();
    }
}
