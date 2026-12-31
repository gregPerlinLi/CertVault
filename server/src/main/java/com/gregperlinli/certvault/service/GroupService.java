package com.gregperlinli.certvault.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.gregperlinli.certvault.audit.AuditAction;
import com.gregperlinli.certvault.audit.AuditEvent;
import com.gregperlinli.certvault.audit.AuditRecorder;
import com.gregperlinli.certvault.audit.AuditTargetType;
import com.gregperlinli.certvault.constant.AccountTypeConstant;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.dto.PageDTO;
import com.gregperlinli.certvault.domain.entities.User;
import com.gregperlinli.certvault.domain.entities.UserGroup;
import com.gregperlinli.certvault.domain.entities.UserGroupMapping;
import com.gregperlinli.certvault.domain.entities.UserGroupMember;
import com.gregperlinli.certvault.domain.exception.ParamValidateException;
import com.gregperlinli.certvault.mapper.UserGroupMapper;
import com.gregperlinli.certvault.mapper.UserGroupMappingMapper;
import com.gregperlinli.certvault.mapper.UserGroupMemberMapper;
import com.gregperlinli.certvault.mapper.UserMapper;
import com.gregperlinli.certvault.security.AuthSessionService;
import com.gregperlinli.certvault.utils.QueryUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * User groups. A group can grant a role to its members, who are added here or come from a sign-in provider.
 * <p>
 * {@link User#getRole()} is always the role in effect, the highest of {@link User#getOwnRole()} and the roles of the
 * groups. It is worked out again here whenever one of them changes, so everything that checks a role only has to look
 * at that field. Rows are locked in the order groups, then users, and read as committed: of two changes at the same
 * time, the later one sees the earlier.
 *
 * @author gregPerlinLi
 * @since 2026-12-31
 */
@Service
@Slf4j
public class GroupService {

    private static final int NAME_MAX = 100;
    private static final int DESCRIPTION_MAX = 500;
    private static final int EXTERNAL_MAX = 255;
    private static final int MAX_MAPPINGS = 50;
    private static final int MAX_MEMBERS_AT_ONCE = 500;
    /** Groups taken from one sign-in */
    private static final int MAX_EXTERNAL = 500;
    private static final int BATCH = 500;
    private static final int SUPERADMIN = AccountTypeConstant.SUPERADMIN.getAccountType();

    private final UserGroupMapper groupMapper;
    private final UserGroupMappingMapper mappingMapper;
    private final UserGroupMemberMapper memberMapper;
    private final UserMapper userMapper;
    private final AuthSessionService authSessionService;
    private final AuditRecorder auditRecorder;
    private final TransactionTemplate tx;
    private final TransactionTemplate ownTx;

    public GroupService(UserGroupMapper groupMapper, UserGroupMappingMapper mappingMapper,
                        UserGroupMemberMapper memberMapper, UserMapper userMapper,
                        AuthSessionService authSessionService, AuditRecorder auditRecorder,
                        PlatformTransactionManager transactions) {
        this.groupMapper = groupMapper;
        this.mappingMapper = mappingMapper;
        this.memberMapper = memberMapper;
        this.userMapper = userMapper;
        this.authSessionService = authSessionService;
        this.auditRecorder = auditRecorder;
        this.tx = new TransactionTemplate(transactions);
        this.tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        this.ownTx = new TransactionTemplate(transactions);
        this.ownTx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        this.ownTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * A group of a sign-in provider
     *
     * @param name exactly as the provider sends it
     */
    public record External(String provider, String name) {
    }

    /** @param role granted to every member, null for none */
    public record Draft(String name, String description, Integer role, List<External> mappings) {
    }

    public record View(String uuid, String name, String description, Integer role, List<External> mappings,
                       long members, LocalDateTime createdAt) {
    }

    /**
     * @param role      role in effect
     * @param manual    added here, and can be removed here
     * @param providers sign-in providers the membership comes from
     */
    public record Member(String username, String displayName, String email, Integer role, boolean manual,
                         List<String> providers) {
    }

    /** A changed role in effect */
    private record Change(User user, int from, int to) {
    }

    // ---- management ----

    public PageDTO<View> list(String keyword, int page, int limit) {
        QueryWrapper<UserGroup> query = new QueryWrapper<>();
        QueryUtils.search(query, keyword, null, null, "name", "description");
        Page<UserGroup> result = groupMapper.selectPage(new Page<>(Math.max(1, page), Math.clamp(limit, 1, 100)),
                query.orderByAsc("name", "id"));
        return new PageDTO<>(result.getTotal(), views(result.getRecords()));
    }

    /**
     * Whether saving hands the superadmin role to people decided elsewhere or not looked at yet, which has to be
     * confirmed: the group grants it from now on, or gets members from another group of a provider
     */
    public boolean needsConfirmation(String uuid, Draft draft) {
        if ( draft == null || !Objects.equals(draft.role(), SUPERADMIN) ) {
            return false;
        }
        UserGroup current = uuid == null ? null : group(uuid, false);
        return current == null || !Objects.equals(current.getRole(), SUPERADMIN)
                || !externals(mappingsOf(List.of(current.getId()))).containsAll(mappings(draft));
    }

    public View create(Draft draft) {
        UserGroup g = new UserGroup().setUuid(UUID.randomUUID().toString()).setCreatedAt(now()).setUpdatedAt(now());
        fill(g, draft);
        Set<External> mappings = mappings(draft);
        try {
            tx.executeWithoutResult(s -> {
                requireFreeName(g);
                groupMapper.insert(g);
                mappings.forEach(m -> insertMapping(g.getId(), m));
            });
        } catch ( DataIntegrityViolationException e ) {
            throw nameTaken();
        }
        return views(List.of(g)).getFirst();
    }

    /** @param actor who does it; must not lose their own role by it */
    public View update(String uuid, Draft draft, Integer actor) {
        Set<External> wanted = mappings(draft);
        UserGroup[] saved = new UserGroup[1];
        List<Change> changes;
        try {
            changes = tx.execute(s -> {
                UserGroup g = group(uuid, true);
                Integer before = g.getRole();
                fill(g, draft);
                requireFreeName(g);
                groupMapper.update(null, new UpdateWrapper<UserGroup>().eq("id", g.getId()).set("name", g.getName())
                        .set("description", g.getDescription()).set("role", g.getRole()).set("updated_at", now()));
                saved[0] = g;

                List<UserGroupMapping> current = mappingsOf(List.of(g.getId()));
                Set<Integer> affected = new TreeSet<>(removeMappings(current.stream()
                        .filter(m -> !wanted.contains(external(m))).toList()));
                Set<External> existing = externals(current);
                wanted.stream().filter(m -> !existing.contains(m)).forEach(m -> insertMapping(g.getId(), m));
                if ( !Objects.equals(before, g.getRole()) ) {
                    affected.addAll(uids(new QueryWrapper<UserGroupMember>().eq("group_id", g.getId())));
                }
                return refreshRoles(affected, actor);
            });
        } catch ( DataIntegrityViolationException e ) {
            throw nameTaken();
        }
        settle(changes, saved[0].getName());
        return views(List.of(saved[0])).getFirst();
    }

    public void delete(String uuid, Integer actor) {
        String[] name = new String[1];
        List<Change> changes = tx.execute(s -> {
            UserGroup g = group(uuid, true);
            name[0] = g.getName();
            Set<Integer> affected = uids(new QueryWrapper<UserGroupMember>().eq("group_id", g.getId()));
            lockUsers(affected);
            memberMapper.delete(new QueryWrapper<UserGroupMember>().eq("group_id", g.getId()));
            mappingMapper.delete(new QueryWrapper<UserGroupMapping>().eq("group_id", g.getId()));
            groupMapper.deleteById(g.getId());
            return refreshRoles(affected, actor);
        });
        settle(changes, name[0]);
    }

    public PageDTO<Member> members(String uuid, String keyword, int page, int limit) {
        UserGroup g = group(uuid, false);
        QueryWrapper<User> query = new QueryWrapper<User>()
                .inSql("id", "SELECT uid FROM " + QueryUtils.table(UserGroupMember.class) + " WHERE group_id = " + g.getId());
        QueryUtils.users(query, keyword, null, true, null);
        Page<User> result = userMapper.selectPage(new Page<>(Math.max(1, page), Math.clamp(limit, 1, 100)), query);
        if ( result.getRecords().isEmpty() ) {
            return new PageDTO<>(result.getTotal(), List.of());
        }
        Map<Long, String> providers = mappingsOf(List.of(g.getId())).stream()
                .collect(Collectors.toMap(UserGroupMapping::getId, UserGroupMapping::getProvider));
        Map<Integer, List<UserGroupMember>> reasons = memberMapper.selectList(new QueryWrapper<UserGroupMember>()
                        .eq("group_id", g.getId()).in("uid", result.getRecords().stream().map(User::getId).toList()))
                .stream().collect(Collectors.groupingBy(UserGroupMember::getUid));
        return new PageDTO<>(result.getTotal(), result.getRecords().stream().map(u -> {
            List<UserGroupMember> why = reasons.getOrDefault(u.getId(), List.of());
            return new Member(u.getUsername(), u.getDisplayName(), u.getEmail(), u.getRole(),
                    why.stream().anyMatch(m -> m.getMappingId() == UserGroupMember.MANUAL),
                    why.stream().map(m -> providers.get(m.getMappingId())).filter(Objects::nonNull).distinct().toList());
        }).toList());
    }

    public void addMembers(String uuid, List<String> usernames, Integer actor) {
        String[] name = new String[1];
        List<Change> changes = tx.execute(s -> {
            UserGroup g = group(uuid, true);
            name[0] = g.getName();
            Set<Integer> uids = new TreeSet<>(uidsOf(usernames));
            lockUsers(uids);
            Set<Integer> present = uids(manual(g).in("uid", uids));
            uids.stream().filter(uid -> !present.contains(uid))
                    .forEach(uid -> insertMember(g.getId(), uid, UserGroupMember.MANUAL));
            return refreshRoles(uids, actor);
        });
        settle(changes, name[0]);
    }

    /** Those who come from a sign-in provider stay for that reason */
    public void removeMembers(String uuid, List<String> usernames, Integer actor) {
        String[] name = new String[1];
        List<Change> changes = tx.execute(s -> {
            UserGroup g = group(uuid, true);
            name[0] = g.getName();
            Set<Integer> uids = uidsOf(usernames);
            lockUsers(uids);
            memberMapper.delete(manual(g).in("uid", uids));
            return refreshRoles(uids, actor);
        });
        settle(changes, name[0]);
    }

    /** Names of the groups users are in */
    public Map<Integer, List<String>> groupNames(Collection<Integer> uids) {
        if ( uids.isEmpty() ) {
            return Map.of();
        }
        List<UserGroupMember> members = memberMapper.selectList(new QueryWrapper<UserGroupMember>().in("uid", uids));
        if ( members.isEmpty() ) {
            return Map.of();
        }
        Map<Long, String> names = groupMapper.selectByIds(members.stream().map(UserGroupMember::getGroupId)
                .collect(Collectors.toSet())).stream().collect(Collectors.toMap(UserGroup::getId, UserGroup::getName));
        return members.stream().filter(m -> names.containsKey(m.getGroupId())).collect(Collectors.groupingBy(
                UserGroupMember::getUid, Collectors.collectingAndThen(Collectors.mapping(
                        m -> names.get(m.getGroupId()), Collectors.toCollection(TreeSet::new)), List::copyOf)));
    }

    // ---- other changes of users and providers ----

    /** Work out the roles in effect after the own roles of users have been changed */
    public void refreshRoles(Collection<Integer> uids) {
        tx.executeWithoutResult(s -> refreshRoles(uids, null));
    }

    /** Deleted users leave their groups */
    public void forget(Collection<Integer> uids) {
        if ( !uids.isEmpty() ) {
            memberMapper.delete(new QueryWrapper<UserGroupMember>().in("uid", uids));
        }
    }

    /**
     * End the memberships that come from a sign-in provider
     *
     * @param links also forget which of its groups belong to which group here
     */
    public void dropProvider(String provider, boolean links, Integer actor) {
        List<Change> changes = tx.execute(s -> {
            List<UserGroupMapping> mappings = mappingMapper.selectList(new QueryWrapper<UserGroupMapping>()
                    .eq("provider", provider));
            // Nobody joins through them meanwhile
            lockGroups(mappings.stream().map(UserGroupMapping::getGroupId).collect(Collectors.toSet()));
            Set<Integer> affected = links ? removeMappings(mappings) : removeMembersOf(mappings);
            return refreshRoles(affected, actor);
        });
        settle(changes, null);
    }

    // ---- sign-in ----

    /**
     * Take over the groups a provider reports for a user who is signing in. Groups the provider does not name any
     * more are left, as are all of them if it sends none.
     *
     * @param names      groups, exactly as sent
     * @param autoCreate add groups that are not linked to one here; they grant no role
     * @return the user with the role now in effect
     */
    public User syncExternal(User user, String provider, Collection<String> names, boolean autoCreate) {
        Set<String> sent = names.stream().map(String::strip).filter(n -> !n.isEmpty() && n.length() <= EXTERNAL_MAX)
                .limit(MAX_EXTERNAL).collect(Collectors.toCollection(TreeSet::new));
        if ( autoCreate ) {
            Set<String> known = mappingsOf(provider).stream().map(UserGroupMapping::getExternalName)
                    .collect(Collectors.toSet());
            sent.stream().filter(n -> !known.contains(n)).forEach(n -> createFor(provider, n));
        }
        // Outside of the transaction, in which MyBatis would answer the same query from its cache
        Set<Long> groups = mappingsOf(provider).stream().filter(m -> sent.contains(m.getExternalName()))
                .map(UserGroupMapping::getGroupId).collect(Collectors.toSet());
        Set<Long> joined = new TreeSet<>();
        Set<Long> left = new TreeSet<>();
        List<Change> changes = tx.execute(s -> {
            lockGroups(groups);
            lockUsers(List.of(user.getId()));
            // Again: links may have been changed until the groups were locked
            Map<Long, UserGroupMapping> mappings = mappingsOf(provider).stream()
                    .collect(Collectors.toMap(UserGroupMapping::getId, Function.identity()));
            Map<Long, UserGroupMember> current = mappings.isEmpty() ? Map.of()
                    : memberMapper.selectList(new QueryWrapper<UserGroupMember>().eq("uid", user.getId())
                    .in("mapping_id", mappings.keySet())).stream()
                    .collect(Collectors.toMap(UserGroupMember::getMappingId, Function.identity()));
            mappings.values().forEach(m -> {
                boolean member = sent.contains(m.getExternalName()) && groups.contains(m.getGroupId());
                UserGroupMember row = current.get(m.getId());
                if ( member && row == null ) {
                    insertMember(m.getGroupId(), user.getId(), m.getId());
                    joined.add(m.getGroupId());
                } else if ( !member && row != null ) {
                    memberMapper.deleteById(row.getId());
                    left.add(m.getGroupId());
                }
            });
            return refreshRoles(List.of(user.getId()), null);
        });
        if ( !joined.isEmpty() || !left.isEmpty() ) {
            auditRecorder.record(AuditEvent.of(AuditAction.GROUP_SYNC).actor(new AuditEvent.Actor(null, null, null, null))
                    .target(AuditTargetType.USER, user.getUsername(), user.getDisplayName()).subject(user.getId())
                    .detail("provider", provider).detail("joined", namesOf(joined)).detail("left", namesOf(left)));
        }
        for ( Change c : changes ) {
            authSessionService.revokeUserSessions(c.user().getId());
            auditRecorder.record(roleChange(c).actor(new AuditEvent.Actor(null, null, null, null))
                    .detail("via", "oidc:" + provider));
        }
        return userMapper.selectById(user.getId());
    }

    /**
     * Groups in the claims of a user
     *
     * @param path name of the claim; with dots also the way to it, such as {@code realm_access.roles}
     */
    public static List<String> externalNames(Map<String, Object> claims, String path) {
        Object value = claims.get(path);
        if ( value == null ) {
            value = claims;
            for ( String part : path.split("\\.") ) {
                value = value instanceof Map<?, ?> map ? map.get(part) : null;
            }
        }
        if ( value instanceof Collection<?> list ) {
            return list.stream().filter(String.class::isInstance).map(String.class::cast).distinct().toList();
        }
        return value instanceof String s && !s.isBlank() ? List.of(s) : List.of();
    }

    /**
     * Add a group for one of a provider. It never takes over a group that exists here: whoever names groups at the
     * provider could get at its role.
     */
    private void createFor(String provider, String external) {
        // Keycloak sends paths
        String path = external.startsWith("/") && external.length() > 1 ? external.substring(1) : external;
        // Leaves room for the provider in the column
        String name = path.length() > 200 ? path.substring(0, 200) : path;
        try {
            ownTx.executeWithoutResult(s -> {
                String free = List.of(name, name + " (" + provider + ")").stream().filter(n -> !nameExists(n, null))
                        .findFirst().orElse(name + " " + UUID.randomUUID().toString().substring(0, 8));
                // After the name, so a group added by another sign-in in between is noticed by one of the two
                if ( mappingsOf(provider).stream().anyMatch(m -> m.getExternalName().equals(external)) ) {
                    return;
                }
                UserGroup g = new UserGroup().setUuid(UUID.randomUUID().toString()).setName(free)
                        .setCreatedAt(now()).setUpdatedAt(now());
                groupMapper.insert(g);
                insertMapping(g.getId(), new External(provider, external));
                log.info("Created group [{}] for a group of {}", free, provider);
            });
        } catch ( DataIntegrityViolationException e ) {
            log.debug("Group [{}] of {} was added at the same time", external, provider);
        }
    }

    // ---- roles ----

    /**
     * Work out the roles in effect; to be called in a transaction, after the change
     *
     * @param actor must not end up with a lower role
     */
    private List<Change> refreshRoles(Collection<Integer> uids, Integer actor) {
        List<Change> changes = new ArrayList<>();
        List<Integer> ids = uids.stream().distinct().sorted().toList();
        for ( int i = 0; i < ids.size(); i += BATCH ) {
            List<Integer> batch = ids.subList(i, Math.min(ids.size(), i + BATCH));
            List<User> users = lockUsers(batch);
            Map<Integer, List<UserGroupMember>> members = memberMapper.selectList(new QueryWrapper<UserGroupMember>()
                    .in("uid", batch)).stream().collect(Collectors.groupingBy(UserGroupMember::getUid));
            Set<Long> groups = members.values().stream().flatMap(List::stream).map(UserGroupMember::getGroupId)
                    .collect(Collectors.toSet());
            Map<Long, Integer> granted = groups.isEmpty() ? Map.of() : groupMapper.selectByIds(groups).stream()
                    .filter(g -> g.getRole() != null).collect(Collectors.toMap(UserGroup::getId, UserGroup::getRole));
            for ( User u : users ) {
                int from = u.getRole();
                int own = u.getOwnRole() == null ? from : u.getOwnRole();
                int to = members.getOrDefault(u.getId(), List.of()).stream()
                        .mapToInt(m -> granted.getOrDefault(m.getGroupId(), 0)).reduce(own, Math::max);
                if ( from == to && u.getOwnRole() != null ) {
                    continue;
                }
                if ( to < from && Objects.equals(u.getId(), actor) ) {
                    throw invalid("You would lose your own role by this. Ask another superadmin to do it.");
                }
                userMapper.update(null, new UpdateWrapper<User>().eq("id", u.getId()).set("own_role", own).set("role", to));
                if ( from != to ) {
                    changes.add(new Change(u, from, to));
                }
            }
        }
        return changes;
    }

    /** Changed roles take effect at once: the sessions end, as after any change of a role */
    private void settle(List<Change> changes, String group) {
        for ( Change c : changes ) {
            authSessionService.revokeUserSessions(c.user().getId());
            auditRecorder.record(roleChange(c).detail("via", "group").detail("group", group));
        }
    }

    private static AuditEvent roleChange(Change c) {
        return AuditEvent.of(AuditAction.USER_ROLE_CHANGE)
                .target(AuditTargetType.USER, c.user().getUsername(), c.user().getDisplayName())
                .subject(c.user().getId()).detail("from", c.from()).detail("to", c.to());
    }

    // ---- rows ----

    private List<User> lockUsers(Collection<Integer> uids) {
        return uids.isEmpty() ? List.of() : userMapper.selectList(new QueryWrapper<User>().in("id", uids)
                .eq("deleted", false).orderByAsc("id").last("FOR UPDATE"));
    }

    private void lockGroups(Set<Long> ids) {
        if ( !ids.isEmpty() ) {
            groupMapper.selectList(new QueryWrapper<UserGroup>().select("id").in("id", ids).orderByAsc("id")
                    .last("FOR UPDATE"));
        }
    }

    private UserGroup group(String uuid, boolean lock) {
        UserGroup g = groupMapper.selectOne(new QueryWrapper<UserGroup>().eq("uuid", uuid)
                .last(lock, "FOR UPDATE"), false);
        if ( g == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The group does not exist.");
        }
        return g;
    }

    private Set<Integer> uidsOf(List<String> usernames) {
        Set<String> wanted = usernames == null ? Set.of() : new HashSet<>(usernames);
        if ( wanted.isEmpty() || wanted.size() > MAX_MEMBERS_AT_ONCE ) {
            throw invalid("Choose between 1 and " + MAX_MEMBERS_AT_ONCE + " users.");
        }
        List<User> users = userMapper.selectList(new QueryWrapper<User>().select("id", "username")
                .in("username", wanted).eq("deleted", false));
        if ( users.size() != wanted.size() ) {
            users.forEach(u -> wanted.remove(u.getUsername()));
            throw invalid("The following users do not exist: " + String.join(", ", wanted));
        }
        return users.stream().map(User::getId).collect(Collectors.toCollection(TreeSet::new));
    }

    private Set<Integer> uids(QueryWrapper<UserGroupMember> query) {
        return memberMapper.selectList(query).stream().map(UserGroupMember::getUid)
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private static QueryWrapper<UserGroupMember> manual(UserGroup g) {
        return new QueryWrapper<UserGroupMember>().eq("group_id", g.getId()).eq("mapping_id", UserGroupMember.MANUAL);
    }

    private void insertMember(Long group, Integer uid, Long mapping) {
        memberMapper.insert(new UserGroupMember().setGroupId(group).setUid(uid).setMappingId(mapping).setCreatedAt(now()));
    }

    private void insertMapping(Long group, External m) {
        mappingMapper.insert(new UserGroupMapping().setGroupId(group).setProvider(m.provider()).setExternalName(m.name()));
    }

    /** @return users who were members through them */
    private Set<Integer> removeMappings(List<UserGroupMapping> mappings) {
        Set<Integer> affected = removeMembersOf(mappings);
        if ( !mappings.isEmpty() ) {
            mappingMapper.deleteByIds(mappings.stream().map(UserGroupMapping::getId).toList());
        }
        return affected;
    }

    private Set<Integer> removeMembersOf(List<UserGroupMapping> mappings) {
        if ( mappings.isEmpty() ) {
            return Set.of();
        }
        List<Long> ids = mappings.stream().map(UserGroupMapping::getId).toList();
        Set<Integer> affected = uids(new QueryWrapper<UserGroupMember>().in("mapping_id", ids));
        lockUsers(affected);
        memberMapper.delete(new QueryWrapper<UserGroupMember>().in("mapping_id", ids));
        return affected;
    }

    private List<UserGroupMapping> mappingsOf(String provider) {
        return mappingMapper.selectList(new QueryWrapper<UserGroupMapping>().eq("provider", provider));
    }

    private List<UserGroupMapping> mappingsOf(Collection<Long> groups) {
        return groups.isEmpty() ? List.of() : mappingMapper.selectList(new QueryWrapper<UserGroupMapping>()
                .in("group_id", groups).orderByAsc("id"));
    }

    private List<String> namesOf(Set<Long> groups) {
        return groups.isEmpty() ? null : groupMapper.selectByIds(groups).stream().map(UserGroup::getName).toList();
    }

    private List<View> views(List<UserGroup> groups) {
        if ( groups.isEmpty() ) {
            return List.of();
        }
        List<Long> ids = groups.stream().map(UserGroup::getId).toList();
        Map<Long, List<UserGroupMapping>> mappings = mappingsOf(ids).stream()
                .collect(Collectors.groupingBy(UserGroupMapping::getGroupId));
        Map<Long, Set<Integer>> members = memberMapper.selectList(new QueryWrapper<UserGroupMember>()
                .select("group_id", "uid").in("group_id", ids)).stream().collect(Collectors.groupingBy(
                UserGroupMember::getGroupId, Collectors.mapping(UserGroupMember::getUid, Collectors.toSet())));
        return groups.stream().map(g -> new View(g.getUuid(), g.getName(), g.getDescription(), g.getRole(),
                mappings.getOrDefault(g.getId(), List.of()).stream().map(GroupService::external).toList(),
                members.getOrDefault(g.getId(), Set.of()).size(), g.getCreatedAt())).toList();
    }

    // ---- values ----

    private static void fill(UserGroup g, Draft draft) {
        String name = draft == null || draft.name() == null ? "" : draft.name().strip();
        // Names of groups added by a sign-in may be longer; they can be kept
        if ( name.isEmpty() || (name.length() > NAME_MAX && !name.equals(g.getName())) ) {
            throw invalid("A group needs a name of up to " + NAME_MAX + " characters.");
        }
        String description = draft.description() == null ? "" : draft.description().strip();
        if ( description.length() > DESCRIPTION_MAX ) {
            throw invalid("The description is too long.");
        }
        Integer role = draft.role();
        if ( role != null && (role < AccountTypeConstant.USER.getAccountType() || role > SUPERADMIN) ) {
            throw invalid("Invalid role: " + role);
        }
        // Everybody has at least this one
        g.setRole(role != null && role == AccountTypeConstant.USER.getAccountType() ? null : role);
        g.setName(name);
        g.setDescription(description.isEmpty() ? null : description);
    }

    private static Set<External> mappings(Draft draft) {
        Set<External> mappings = new LinkedHashSet<>();
        if ( draft == null ) {
            throw invalid("Nothing to save.");
        }
        for ( External m : draft.mappings() == null ? List.<External>of() : draft.mappings() ) {
            String name = m == null || m.name() == null ? "" : m.name().strip();
            if ( m == null || m.provider() == null || m.provider().isBlank() || name.isEmpty() || name.length() > EXTERNAL_MAX ) {
                throw invalid("Each linked group needs a sign-in provider and a name.");
            }
            mappings.add(new External(m.provider(), name));
        }
        if ( mappings.size() > MAX_MAPPINGS ) {
            throw invalid("At most " + MAX_MAPPINGS + " linked groups.");
        }
        return mappings;
    }

    private static Set<External> externals(List<UserGroupMapping> mappings) {
        return mappings.stream().map(GroupService::external).collect(Collectors.toSet());
    }

    private static External external(UserGroupMapping m) {
        return new External(m.getProvider(), m.getExternalName());
    }

    private void requireFreeName(UserGroup g) {
        if ( nameExists(g.getName(), g.getId()) ) {
            throw nameTaken();
        }
    }

    private boolean nameExists(String name, Long except) {
        return groupMapper.exists(new QueryWrapper<UserGroup>().eq("name", name).ne(except != null, "id", except));
    }

    private static LocalDateTime now() {
        return LocalDateTime.now().truncatedTo(ChronoUnit.MILLIS);
    }

    private static ParamValidateException nameTaken() {
        return invalid("There already is a group with this name.");
    }

    private static ParamValidateException invalid(String message) {
        return new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), message);
    }
}
