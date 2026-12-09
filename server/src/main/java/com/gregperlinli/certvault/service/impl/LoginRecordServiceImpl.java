package com.gregperlinli.certvault.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.gregperlinli.certvault.constant.AccountTypeConstant;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.dto.LoginRecordDTO;
import com.gregperlinli.certvault.domain.dto.PageDTO;
import com.gregperlinli.certvault.domain.entities.LoginRecord;
import com.gregperlinli.certvault.domain.entities.User;
import com.gregperlinli.certvault.domain.exception.ParamValidateException;
import com.gregperlinli.certvault.mapper.LoginRecordMapper;
import com.gregperlinli.certvault.service.interfaces.ILoginRecordService;
import com.gregperlinli.certvault.service.interfaces.IUserService;
import com.gregperlinli.certvault.utils.QueryUtils;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import com.gregperlinli.certvault.security.AuthSessionService;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 User Login Record Service Implementation
 *
 * @author gregPerlinLi
 * @since 2025-04-05
 */
@Service
@Slf4j
public class LoginRecordServiceImpl extends ServiceImpl<LoginRecordMapper, LoginRecord> implements ILoginRecordService {

    @Resource
    IUserService userService;

    @Resource
    @Lazy
    AuthSessionService authSessionService;

    @Override
    public PageDTO<LoginRecordDTO> getLoginRecords(String keyword, Integer status, String currentSessionId, Integer page, Integer limit, Boolean isAsc, String orderBy) {
        if ( status == null ) {
            status = -1;
        }
        Page<LoginRecord> loginRecordPage = new Page<>(page, limit);
        Page<LoginRecord> resultPage;
        QueryWrapper<LoginRecord> loginRecordQueryWrapper = new QueryWrapper<>();
        if ( status == 0 ) {
            loginRecordQueryWrapper.eq("online", false);
        } else if ( status == 1 ) {
            loginRecordQueryWrapper.eq("online", true);
        }
        if ( QueryUtils.hasText(keyword) ) {
            List<Integer> uids = userService.list(new QueryWrapper<User>()
                            .select("id")
                            .eq("deleted", false)
                            .and(w -> w.like("username", keyword.trim()).or().like("display_name", keyword.trim())))
                    .stream().map(User::getId).toList();
            QueryUtils.search(loginRecordQueryWrapper, keyword, "uid", uids, "ip", "region", "province", "city");
        }
        boolean asc = isAsc == null || isAsc;
        if ( orderBy != null ) {
            switch (orderBy) {
                case "user" -> loginRecordQueryWrapper.orderBy(true, asc, QueryUtils.usernameOf(LoginRecord.class, "uid"));
                case "status" -> loginRecordQueryWrapper.orderBy(true, asc, "online");
                case "loginTime" -> loginRecordQueryWrapper.orderBy(true, asc, "login_time");
                case "ip" -> loginRecordQueryWrapper.orderBy(true, asc, "ip");
                case "region" -> loginRecordQueryWrapper.orderBy(true, asc, "region", "province", "city");
                case "province" -> loginRecordQueryWrapper.orderBy(true, asc, "province");
                case "city" -> loginRecordQueryWrapper.orderBy(true, asc, "city");
                case "platform" -> loginRecordQueryWrapper.orderBy(true, asc, "platform");
                case "os" -> loginRecordQueryWrapper.orderBy(true, asc, "os");
                case "browser" -> loginRecordQueryWrapper.orderBy(true, asc, "browser");
                default -> {
                }
            }
        }
        loginRecordQueryWrapper.orderByDesc("login_time");
        resultPage = this.page(loginRecordPage, loginRecordQueryWrapper);
        if ( resultPage.getSize() == 0 || resultPage.getRecords() == null || resultPage.getRecords().isEmpty() ) {
            return new PageDTO<>(resultPage.getTotal(), null);
        }
        Set<Integer> uids = resultPage.getRecords().stream()
                .map(LoginRecord::getUid).collect(Collectors.toSet());
        Map<Integer, String> userMap = userService.listByIds(uids)
                .stream().collect(Collectors.toMap(User::getId, User::getUsername));
        return new PageDTO<>(resultPage.getTotal(),
                resultPage.getRecords().stream().map(loginRecord -> {
                    LoginRecordDTO dto = new LoginRecordDTO();
                    dto.setUuid(loginRecord.getUuid());
                    dto.setUsername(userMap.getOrDefault(loginRecord.getUid(), "Unknown"));
                    dto.setIpAddress(loginRecord.getIp());
                    dto.setRegion(loginRecord.getRegion());
                    dto.setProvince(loginRecord.getProvince());
                    dto.setCity(loginRecord.getCity());
                    dto.setBrowser(loginRecord.getBrowser());
                    dto.setOs(loginRecord.getOs());
                    dto.setPlatform(loginRecord.getPlatform());
                    dto.setLoginTime(loginRecord.getLoginTime());
                    dto.setIsOnline(loginRecord.getOnline());
                    if ( Objects.equals(loginRecord.getUuid(), currentSessionId) ) {
                        dto.setIsCurrentSession(true);
                    }
                    return dto;
                }).toList());
    }

    @Override
    public PageDTO<LoginRecordDTO> getUserLoginRecords(String username, Integer status, String currentSessionId, Integer page, Integer limit, Boolean isAsc, String orderBy) {
        if ( status == null ) {
            status = -1;
        }
        Page<LoginRecord> loginRecordPage = new Page<>(page, limit);
        Page<LoginRecord> resultPage;
        QueryWrapper<User> userQueryWrapper = new QueryWrapper<>();
        userQueryWrapper.eq("username", username)
                .eq("deleted", false);
        User user = userService.getOne(userQueryWrapper);
        if ( user == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The user does not exist.");
        }
        QueryWrapper<LoginRecord> loginRecordQueryWrapper = new QueryWrapper<>();
        loginRecordQueryWrapper.eq("uid", user.getId());
        if ( status == 0 ) {
            loginRecordQueryWrapper.eq("online", false);
        } else if ( status == 1 ) {
            loginRecordQueryWrapper.eq("online", true);
        }
        boolean asc = isAsc == null || isAsc;
        if ( orderBy != null ) {
            switch (orderBy) {
                case "user" -> loginRecordQueryWrapper.orderBy(true, asc, QueryUtils.usernameOf(LoginRecord.class, "uid"));
                case "status" -> loginRecordQueryWrapper.orderBy(true, asc, "online");
                case "loginTime" -> loginRecordQueryWrapper.orderBy(true, asc, "login_time");
                case "ip" -> loginRecordQueryWrapper.orderBy(true, asc, "ip");
                case "region" -> loginRecordQueryWrapper.orderBy(true, asc, "region", "province", "city");
                case "province" -> loginRecordQueryWrapper.orderBy(true, asc, "province");
                case "city" -> loginRecordQueryWrapper.orderBy(true, asc, "city");
                case "platform" -> loginRecordQueryWrapper.orderBy(true, asc, "platform");
                case "os" -> loginRecordQueryWrapper.orderBy(true, asc, "os");
                case "browser" -> loginRecordQueryWrapper.orderBy(true, asc, "browser");
                default -> {
                }
            }
        }
        loginRecordQueryWrapper.orderByDesc("login_time");
        resultPage = this.page(loginRecordPage, loginRecordQueryWrapper);
        if ( resultPage.getSize() == 0 || resultPage.getRecords() == null || resultPage.getRecords().isEmpty() ) {
            return new PageDTO<>(resultPage.getTotal(), null);
        }
        return new PageDTO<>(resultPage.getTotal(), resultPage.getRecords().stream().map(loginRecord -> {
            LoginRecordDTO dto = new LoginRecordDTO();
            dto.setUuid(loginRecord.getUuid());
            dto.setUsername(user.getUsername());
            dto.setIpAddress(loginRecord.getIp());
            dto.setRegion(loginRecord.getRegion());
            dto.setProvince(loginRecord.getProvince());
            dto.setCity(loginRecord.getCity());
            dto.setBrowser(loginRecord.getBrowser());
            dto.setOs(loginRecord.getOs());
            dto.setPlatform(loginRecord.getPlatform());
            dto.setLoginTime(loginRecord.getLoginTime());
            dto.setIsOnline(loginRecord.getOnline());
            if ( Objects.equals(loginRecord.getUuid(), currentSessionId) ) {
                dto.setIsCurrentSession(true);
            }
            return dto;
        }).toList());
    }

    @Override
    public boolean sessionForceLogout(String username, String uuid) {
        QueryWrapper<User> userQueryWrapper = new QueryWrapper<>();
        userQueryWrapper.eq("username", username)
                .eq("deleted", false);
        User user = userService.getOne(userQueryWrapper);
        if ( user == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The user does not exist.");
        }
        QueryWrapper<LoginRecord> loginRecordQueryWrapper = new QueryWrapper<>();
        loginRecordQueryWrapper.eq("uuid", uuid);
        LoginRecord loginRecord = this.getOne(loginRecordQueryWrapper);
        if ( loginRecord == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The login record does not exist.");
        }
        if (
                !Objects.equals(loginRecord.getUid(), user.getId()) &&
                user.getRole() != AccountTypeConstant.SUPERADMIN.getAccountType()
        ) {
            throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(), "The login record is not yours.");
        }
        authSessionService.revokeSession(loginRecord.getUuid());
        log.info("Session force logout: {}", loginRecord.getUuid());
        return true;
    }

    @Override
    public boolean userForceLogout(String username) {
        QueryWrapper<User> userQueryWrapper = new QueryWrapper<>();
        userQueryWrapper.eq("username", username)
                .eq("deleted", false);
        User user = userService.getOne(userQueryWrapper);
        if ( user == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The user does not exist.");
        }
        int count = authSessionService.revokeUserSessions(user.getId());
        log.info("User force logout: {}, {} session(s) ended", username, count);
        return count > 0;
    }
}
