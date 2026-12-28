package com.gregperlinli.certvault.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.dto.AuditFilter;
import com.gregperlinli.certvault.domain.dto.AuditLogDTO;
import com.gregperlinli.certvault.domain.dto.PageDTO;
import com.gregperlinli.certvault.domain.entities.AuditLog;
import com.gregperlinli.certvault.domain.entities.User;
import com.gregperlinli.certvault.domain.exception.ParamValidateException;
import com.gregperlinli.certvault.mapper.AuditLogMapper;
import com.gregperlinli.certvault.mapper.UserMapper;
import com.gregperlinli.certvault.service.interfaces.IAuditLogService;
import com.gregperlinli.certvault.utils.QueryUtils;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * Audit Log Service Implementation
 *
 * @author gregPerlinLi
 * @since 2026-12-11
 */
@Service
@Slf4j
public class AuditLogServiceImpl extends ServiceImpl<AuditLogMapper, AuditLog> implements IAuditLogService {

    private static final JsonMapper JSON = JsonMapper.shared();

    private static final int DEFAULT_DAYS = 7;

    private static final int MAX_LIMIT = 200;

    private static final int EXPORT_BATCH = 1000;

    @Resource
    UserMapper userMapper;

    @Override
    public PageDTO<AuditLogDTO> getAuditLogs(AuditFilter filter, Integer page, Integer limit, Boolean isAsc, String orderBy) {
        QueryWrapper<AuditLog> wrapper = filtered(filter, true);
        boolean asc = isAsc != null && isAsc;
        if ( "actor".equals(orderBy) ) {
            wrapper.orderBy(true, asc, "actor_username");
        }
        wrapper.orderBy(true, "actor".equals(orderBy) ? false : asc, "created_at");
        wrapper.orderBy(true, false, "id");
        Page<AuditLog> result = this.page(new Page<>(page(page), limit(limit)), wrapper);
        if ( result.getRecords() == null || result.getRecords().isEmpty() ) {
            return new PageDTO<>(result.getTotal(), null);
        }
        Map<Integer, String> users = usernames(result.getRecords());
        return new PageDTO<>(result.getTotal(), result.getRecords().stream().map(e -> full(e, users)).toList());
    }

    @Override
    public PageDTO<AuditLogDTO> getUserAuditLogs(String username, AuditFilter filter, Integer page, Integer limit) {
        User user = userMapper.selectOne(new QueryWrapper<User>().eq("username", username).eq("deleted", false), false);
        if ( user == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The user does not exist.");
        }
        AuditFilter scoped = filter == null ? AuditFilter.NONE : new AuditFilter(filter.from(), filter.to(), null,
                filter.category(), filter.action(), filter.risk(), filter.success(), null, filter.keyword(), null);
        QueryWrapper<AuditLog> wrapper = filtered(scoped, true);
        Integer uid = user.getId();
        wrapper.and(w -> w.eq("actor_uid", uid).or().eq("subject_uid", uid));
        wrapper.orderByDesc("created_at").orderByDesc("id");
        Page<AuditLog> result = this.page(new Page<>(page(page), limit(limit)), wrapper);
        if ( result.getRecords() == null || result.getRecords().isEmpty() ) {
            return new PageDTO<>(result.getTotal(), null);
        }
        Map<Integer, String> users = usernames(result.getRecords());
        return new PageDTO<>(result.getTotal(), result.getRecords().stream().map(e -> scoped(e, uid, users)).toList());
    }

    @Override
    public long export(AuditFilter filter, int max, Consumer<AuditLogDTO> sink) {
        QueryWrapper<AuditLog> base = filtered(filter, true);
        long written = 0;
        Long lastId = null;
        while ( written < max ) {
            QueryWrapper<AuditLog> wrapper = base.clone();
            if ( lastId != null ) {
                wrapper.lt("id", lastId);
            }
            wrapper.orderByDesc("id").last("LIMIT " + Math.min(EXPORT_BATCH, max - written));
            List<AuditLog> batch = this.list(wrapper);
            if ( batch.isEmpty() ) {
                break;
            }
            Map<Integer, String> users = usernames(batch);
            for ( AuditLog entry : batch ) {
                sink.accept(full(entry, users));
            }
            written += batch.size();
            lastId = batch.getLast().getId();
            if ( batch.size() < EXPORT_BATCH ) {
                break;
            }
        }
        return written;
    }

    @Override
    public long count(AuditFilter filter) {
        return this.count(filtered(filter, true));
    }

    private QueryWrapper<AuditLog> filtered(AuditFilter filter, boolean defaultRange) {
        AuditFilter f = filter == null ? AuditFilter.NONE : filter;
        QueryWrapper<AuditLog> wrapper = new QueryWrapper<>();
        LocalDateTime from = f.from();
        if ( from == null && defaultRange && f.to() == null ) {
            from = LocalDateTime.now().minusDays(DEFAULT_DAYS);
        }
        wrapper.ge(from != null, "created_at", from);
        wrapper.lt(f.to() != null, "created_at", f.to());
        wrapper.eq(QueryUtils.hasText(f.actor()), "actor_username", trim(f.actor()));
        wrapper.eq(QueryUtils.hasText(f.category()), "category", upper(f.category()));
        wrapper.eq(QueryUtils.hasText(f.action()), "action", upper(f.action()));
        wrapper.eq(QueryUtils.hasText(f.risk()), "risk", upper(f.risk()));
        wrapper.eq(f.success() != null, "success", f.success());
        wrapper.likeRight(QueryUtils.hasText(f.ip()), "ip", trim(f.ip()));
        wrapper.eq(QueryUtils.hasText(f.client()), "client", upper(f.client()));
        if ( QueryUtils.hasText(f.keyword()) ) {
            String keyword = f.keyword().trim();
            wrapper.and(w -> w.like("target_name", keyword).or().eq("target_id", keyword));
        }
        return wrapper;
    }

    private Map<Integer, String> usernames(List<AuditLog> entries) {
        Set<Integer> uids = entries.stream()
                .flatMap(e -> java.util.stream.Stream.of(e.getActorUid(), e.getSubjectUid()))
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if ( uids.isEmpty() ) {
            return Map.of();
        }
        return userMapper.selectByIds(uids).stream().collect(Collectors.toMap(User::getId, User::getUsername));
    }

    private static AuditLogDTO full(AuditLog e, Map<Integer, String> users) {
        AuditLogDTO dto = base(e, users);
        dto.setActor(e.getActorUsername());
        dto.setSessionId(e.getSessionId());
        dto.setApiTokenUuid(e.getApiTokenUuid());
        dto.setApiTokenName(e.getApiTokenName());
        dto.setClientName(e.getClientName());
        dto.setIp(e.getIp());
        dto.setUserAgent(e.getUserAgent());
        return dto;
    }

    /**
     * User view: own actions in full; actions by others show only the actor's role, except failed
     * logins against the account, which keep the IP.
     */
    private static AuditLogDTO scoped(AuditLog e, Integer uid, Map<Integer, String> users) {
        if ( Objects.equals(e.getActorUid(), uid) ) {
            AuditLogDTO dto = full(e, users);
            dto.setSelf(true);
            return dto;
        }
        AuditLogDTO dto = base(e, users);
        dto.setSelf(false);
        if ( "LOGIN_FAILED".equals(e.getAction()) ) {
            dto.setIp(e.getIp());
            dto.setClient(e.getClient());
        } else {
            dto.setClient(null);
        }
        return dto;
    }

    private static AuditLogDTO base(AuditLog e, Map<Integer, String> users) {
        AuditLogDTO dto = new AuditLogDTO();
        dto.setUuid(e.getUuid());
        dto.setTime(e.getCreatedAt());
        dto.setCategory(e.getCategory());
        dto.setAction(e.getAction());
        dto.setRisk(e.getRisk());
        dto.setSuccess(e.getSuccess());
        dto.setCode(e.getCode());
        dto.setMessage(e.getMessage());
        dto.setActorRole(e.getActorRole());
        dto.setClient(e.getClient());
        dto.setTargetType(e.getTargetType());
        dto.setTargetId(e.getTargetId());
        dto.setTargetName(e.getTargetName());
        if ( e.getSubjectUid() != null ) {
            dto.setSubject(users.get(e.getSubjectUid()));
        }
        if ( e.getDetail() != null ) {
            try {
                dto.setDetail(JSON.readTree(e.getDetail()));
            } catch ( Exception ex ) {
                log.debug("Invalid audit detail in {}", e.getUuid());
            }
        }
        return dto;
    }

    private static int page(Integer page) {
        return page == null || page < 1 ? 1 : page;
    }

    private static int limit(Integer limit) {
        return limit == null || limit < 1 ? 10 : Math.min(limit, MAX_LIMIT);
    }

    private static String trim(String s) {
        return s == null ? null : s.trim();
    }

    private static String upper(String s) {
        return s == null ? null : s.trim().toUpperCase(Locale.ROOT);
    }
}
