package com.gregperlinli.certvault.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.gregperlinli.certvault.constant.AccountTypeConstant;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.dto.ApiTokenDTO;
import com.gregperlinli.certvault.domain.dto.CreateApiTokenDTO;
import com.gregperlinli.certvault.domain.dto.CreatedApiTokenDTO;
import com.gregperlinli.certvault.domain.dto.PageDTO;
import com.gregperlinli.certvault.domain.entities.ApiToken;
import com.gregperlinli.certvault.domain.entities.User;
import com.gregperlinli.certvault.domain.exception.ParamValidateException;
import com.gregperlinli.certvault.utils.QueryUtils;
import com.gregperlinli.certvault.mapper.ApiTokenMapper;
import com.gregperlinli.certvault.mapper.UserMapper;
import com.gregperlinli.certvault.security.CertVaultAuthenticationToken;
import com.gregperlinli.certvault.security.CertVaultPrincipal;
import com.gregperlinli.certvault.security.TokenPermission;
import com.gregperlinli.certvault.security.TokenPermission;
import com.gregperlinli.certvault.security.TokenScope;
import com.gregperlinli.certvault.service.interfaces.IApiTokenService;
import com.gregperlinli.certvault.utils.AuthUtils;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * API Token Service Implementation
 *
 * @author gregPerlinLi
 * @since 2026-11-30
 */
@Service
@Slf4j
public class ApiTokenServiceImpl extends ServiceImpl<ApiTokenMapper, ApiToken> implements IApiTokenService {

    public static final String TOKEN_PREFIX = "cvt_";

    private static final int MAX_TOKENS_PER_USER = 50;

    private static final int MAX_EXPIRES_IN_DAYS = 3650;

    @Resource
    UserMapper userMapper;

    @Override
    public CreatedApiTokenDTO createToken(String username, CreateApiTokenDTO dto) {
        User user = getActiveUser(username);
        if ( dto == null || dto.getName() == null || dto.getName().isBlank() || dto.getName().length() > 100 ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), "The token name must be 1-100 characters.");
        }
        if ( dto.getScopes() == null || dto.getScopes().isEmpty() ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), "At least one scope is required.");
        }
        for ( String scope : dto.getScopes() ) {
            if ( !TokenScope.isValid(scope) ) {
                throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), "Unknown scope: " + scope);
            }
        }
        if ( dto.getScopes().contains(TokenScope.ADMIN.getValue())
                && user.getRole() < AccountTypeConstant.ADMIN.getAccountType() ) {
            throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(), "The admin scope requires an admin account.");
        }
        Set<String> permissions = dto.getPermissions() == null ? Set.of() : dto.getPermissions();
        for ( String value : permissions ) {
            TokenPermission permission = TokenPermission.of(value);
            if ( permission == null ) {
                throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), "Unknown permission: " + value);
            }
            if ( !dto.getScopes().contains(permission.scope().getValue()) ) {
                throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(),
                        "The " + value + " permission requires the " + permission.scope().getValue() + " scope.");
            }
            if ( user.getRole() < permission.minRole().getAccountType() ) {
                throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(),
                        "Your account cannot grant the " + value + " permission.");
            }
        }
        Integer days = dto.getExpiresInDays();
        if ( days != null && (days < 0 || days > MAX_EXPIRES_IN_DAYS) ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), "expiresInDays must be between 0 and " + MAX_EXPIRES_IN_DAYS + ".");
        }
        long active = this.count(new QueryWrapper<ApiToken>().eq("uid", user.getId()).eq("revoked", false));
        if ( active >= MAX_TOKENS_PER_USER ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), "Too many API tokens, revoke unused tokens first.");
        }

        String raw = TOKEN_PREFIX + AuthUtils.randomToken(32);
        LocalDateTime now = LocalDateTime.now();
        ApiToken token = new ApiToken();
        token.setUuid(UUID.randomUUID().toString());
        token.setUid(user.getId());
        token.setName(dto.getName().trim());
        token.setTokenPrefix(raw.substring(0, TOKEN_PREFIX.length() + 4));
        token.setTokenHash(AuthUtils.sha256(raw));
        token.setScopes(Arrays.stream(TokenScope.values())
                .map(TokenScope::getValue)
                .filter(dto.getScopes()::contains)
                .collect(Collectors.joining(",")));
        token.setPermissions(TokenPermission.join(permissions));
        token.setExpiresAt(days == null || days == 0 ? null : now.plusDays(days));
        token.setCreatedAt(now);
        token.setRevoked(false);
        this.save(token);
        log.info("User [{}] created API token: {} ({})", username, token.getName(), token.getUuid());
        return new CreatedApiTokenDTO(raw, new ApiTokenDTO(token, user.getUsername()));
    }

    @Override
    public PageDTO<ApiTokenDTO> listTokens(String username, String keyword, String status, Integer page, Integer limit, Boolean isAsc, String orderBy) {
        QueryWrapper<ApiToken> wrapper = new QueryWrapper<>();
        if ( username != null ) {
            wrapper.eq("uid", getActiveUser(username).getId());
        }
        if ( QueryUtils.hasText(keyword) ) {
            List<Integer> uids = userMapper.selectList(new QueryWrapper<User>()
                            .select("id")
                            .eq("deleted", false)
                            .and(w -> w.like("username", keyword.trim()).or().like("display_name", keyword.trim())))
                    .stream().map(User::getId).toList();
            QueryUtils.search(wrapper, keyword, "uid", uids, "name", "token_prefix");
        }
        LocalDateTime now = LocalDateTime.now();
        if ( status != null ) {
            switch (status) {
                case "active" -> wrapper.eq("revoked", false)
                        .and(w -> w.isNull("expires_at").or().gt("expires_at", now));
                case "expired" -> wrapper.eq("revoked", false).le("expires_at", now);
                case "revoked" -> wrapper.eq("revoked", true);
                default -> {
                }
            }
        }
        boolean asc = isAsc == null || isAsc;
        if ( orderBy != null ) {
            switch (orderBy) {
                case "name" -> wrapper.orderBy(true, asc, "name");
                case "owner" -> wrapper.orderBy(true, asc, QueryUtils.usernameOf(ApiToken.class, "uid"));
                case "prefix" -> wrapper.orderBy(true, asc, "token_prefix");
                case "scopes" -> wrapper.orderBy(true, asc, "scopes");
                case "status" -> wrapper.orderBy(true, asc, "revoked", "expires_at");
                case "expiresAt" -> wrapper.orderBy(true, asc, "expires_at");
                case "lastUsedAt" -> wrapper.orderBy(true, asc, "last_used_at");
                case "createdAt" -> wrapper.orderBy(true, asc, "created_at");
                default -> {
                }
            }
        }
        wrapper.orderByDesc("created_at");
        Page<ApiToken> result = this.page(new Page<>(page, limit), wrapper);
        if ( result.getRecords() == null || result.getRecords().isEmpty() ) {
            return new PageDTO<>(result.getTotal(), null);
        }
        Set<Integer> uids = result.getRecords().stream().map(ApiToken::getUid).collect(Collectors.toSet());
        Map<Integer, String> owners = userMapper.selectByIds(uids).stream()
                .collect(Collectors.toMap(User::getId, User::getUsername));
        return new PageDTO<>(result.getTotal(), result.getRecords().stream()
                .map(t -> new ApiTokenDTO(t, owners.getOrDefault(t.getUid(), "Unknown")))
                .toList());
    }

    @Override
    public boolean revokeToken(String username, String uuid) {
        ApiToken token = this.getOne(new QueryWrapper<ApiToken>().eq("uuid", uuid));
        if ( token == null || (username != null && !Objects.equals(token.getUid(), getActiveUser(username).getId())) ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The API token does not exist.");
        }
        if ( Boolean.TRUE.equals(token.getRevoked()) ) {
            return true;
        }
        token.setRevoked(true);
        log.info("API token revoked: {} ({})", token.getName(), token.getUuid());
        return this.updateById(token);
    }

    @Override
    public void revokeUserTokens(Integer uid) {
        this.update(new UpdateWrapper<ApiToken>().eq("uid", uid).eq("revoked", false).set("revoked", true));
    }

    @Override
    public CertVaultAuthenticationToken authenticate(String rawToken) {
        if ( rawToken == null || !rawToken.startsWith(TOKEN_PREFIX) ) {
            return null;
        }
        ApiToken token = this.getOne(new QueryWrapper<ApiToken>().eq("token_hash", AuthUtils.sha256(rawToken)));
        LocalDateTime now = LocalDateTime.now();
        if ( token == null || Boolean.TRUE.equals(token.getRevoked())
                || (token.getExpiresAt() != null && token.getExpiresAt().isBefore(now)) ) {
            return null;
        }
        User user = userMapper.selectById(token.getUid());
        if ( user == null || Boolean.TRUE.equals(user.getDeleted()) ) {
            return null;
        }
        Set<String> scopes = TokenScope.parse(token.getScopes());
        // The effective role is the intersection of the token scope and the current role of the owner
        Integer effectiveRole = scopes.contains(TokenScope.ADMIN.getValue())
                ? user.getRole()
                : AccountTypeConstant.USER.getAccountType();
        List<GrantedAuthority> authorities = new ArrayList<>();
        authorities.add(new SimpleGrantedAuthority("ROLE_" + AuthUtils.roleIdToRoleName(effectiveRole)));
        scopes.stream().map(s -> new SimpleGrantedAuthority("SCOPE_" + s)).forEach(authorities::add);

        if ( token.getLastUsedAt() == null || token.getLastUsedAt().plusMinutes(1).isBefore(now) ) {
            this.update(new UpdateWrapper<ApiToken>().eq("id", token.getId()).set("last_used_at", now));
        }
        CertVaultPrincipal principal = new CertVaultPrincipal(
                user.getId(), user.getUsername(), effectiveRole, null, token.getUuid(), scopes,
                TokenPermission.parse(token.getPermissions())
        );
        return new CertVaultAuthenticationToken(principal, authorities);
    }

    private User getActiveUser(String username) {
        User user = userMapper.selectOne(new QueryWrapper<User>().eq("username", username).eq("deleted", false));
        if ( user == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The user does not exist.");
        }
        return user;
    }
}
