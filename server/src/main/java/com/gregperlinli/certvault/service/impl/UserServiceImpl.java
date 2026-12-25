package com.gregperlinli.certvault.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.gregperlinli.certvault.constant.AccountTypeConstant;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.dto.*;
import com.gregperlinli.certvault.domain.entities.User;
import com.gregperlinli.certvault.domain.entities.UserIdentity;
import com.gregperlinli.certvault.domain.exception.ParamValidateException;
import com.gregperlinli.certvault.mapper.UserIdentityMapper;
import com.gregperlinli.certvault.mapper.UserMapper;
import com.gregperlinli.certvault.security.AuthSessionService;
import com.gregperlinli.certvault.security.IdentityProof;
import com.gregperlinli.certvault.service.interfaces.IApiTokenService;
import com.gregperlinli.certvault.service.interfaces.IUserService;
import com.gregperlinli.certvault.utils.*;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * <p>
 * 用户 服务实现类
 * </p>
 *
 * @author gregPerlinLi
 * @version 1.0.0
 * @className UserServiceImpl
 * @since 2025-03-03
 */
@Service
@Slf4j
public class UserServiceImpl extends ServiceImpl<UserMapper, User> implements IUserService {

    @Resource
    UserIdentityMapper userIdentityMapper;

    @Resource
    @Lazy
    AuthSessionService authSessionService;

    @Resource
    @Lazy
    IApiTokenService apiTokenService;

    @Resource
    @Lazy
    com.gregperlinli.certvault.oauth.OAuthGrantService oauthGrantService;

    /**
     * End the sessions of users whose role or status changed, so the change takes effect immediately
     */
    private void endSessionsOf(List<User> users, boolean revokeApiTokens) {
        for ( User u : users ) {
            authSessionService.revokeUserSessions(u.getId());
            if ( revokeApiTokens ) {
                apiTokenService.revokeUserTokens(u.getId());
                oauthGrantService.revokeUser(u.getId());
                // A new account with this username gets the same row
                passkeyService.removeAll(u.getId());
            }
        }
    }

    @Resource
    @Lazy
    com.gregperlinli.certvault.security.PasskeyService passkeyService;

    @Resource
    @Lazy
    com.gregperlinli.certvault.security.IdentityVerifier identityVerifier;

    private static final int BATCH_SIZE = 500;

    //////////////////////////////////////////////////
    //   The following is the general user method   //
    //////////////////////////////////////////////////

    @Override
    public User authenticate(String account, String password) {
        if ( !GenericUtils.allOfNullable(account, password) ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), "The parameter cannot be null.");
        }
        // Username Search
        User user = this.getOne(new QueryWrapper<User>().eq("username", account).eq("deleted", false));
        if ( user == null ) {
            // Email Search
            user = this.getOne(new QueryWrapper<User>().eq("email", account).eq("deleted", false), false);
        }
        if ( user != null && AuthUtils.matchesPassword(password, user.getPassword()) ) {
            return user;
        }
        return null;
    }

    @Override
    public UserProfileDTO getOwnProfile(String username) {
        if ( !GenericUtils.ofNullable(username) ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), "The parameter cannot be empty.");
        }
        QueryWrapper<User> queryWrapper = new QueryWrapper<>();
        queryWrapper.eq("username", username)
                .eq("deleted", false);
        User user = this.getOne(queryWrapper);
        if ( user != null ) {
            return new UserProfileDTO(user);
        }
        throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), "The user does not exist.");
    }

    @Transactional(rollbackFor = Exception.class)
    @Override
    public User resolveExternalUser(String provider, String subject, String email, boolean emailVerified,
                                    String preferredUsername, String displayName) {
        if ( !GenericUtils.allOfNullable(provider, subject) ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), "The external identity is incomplete.");
        }
        // 1. Already linked identity
        UserIdentity identity = userIdentityMapper.selectOne(
                new QueryWrapper<UserIdentity>().eq("provider", provider).eq("subject", subject)
        );
        if ( identity != null ) {
            User user = this.getById(identity.getUid());
            if ( user != null && !Boolean.TRUE.equals(user.getDeleted()) ) {
                return user;
            }
            // The linked account has been deleted, drop the stale link
            userIdentityMapper.deleteById(identity.getId());
        }
        // 2. Link to an existing account by verified email
        User user = null;
        if ( email != null && !email.isBlank() ) {
            if ( !emailVerified ) {
                throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(), "The email address of the external account is not verified.");
            }
            user = this.getOne(new QueryWrapper<User>().eq("email", email).eq("deleted", false), false);
        }
        // 3. Create a new account
        if ( user == null ) {
            if ( email == null || email.isBlank() ) {
                throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(), "The external account does not provide an email address.");
            }
            LocalDateTime now = LocalDateTime.now();
            user = new User();
            user.setUsername(uniqueUsername(preferredUsername, email));
            user.setEmail(email);
            user.setDisplayName(displayName == null || displayName.isBlank() ? user.getUsername() : displayName);
            user.setRole(AccountTypeConstant.USER.getAccountType());
            user.setCreatedAt(now);
            user.setModifiedAt(now);
            user.setDeleted(false);
            this.save(user);
            log.info("Created user [{}] from external identity {}:{}", user.getUsername(), provider, subject);
        }
        UserIdentity link = new UserIdentity();
        link.setUid(user.getId());
        link.setProvider(provider);
        link.setSubject(subject);
        link.setCreatedAt(LocalDateTime.now());
        userIdentityMapper.insert(link);
        return user;
    }

    private String uniqueUsername(String preferred, String email) {
        String base = preferred;
        if ( base == null || base.isBlank() ) {
            base = email.substring(0, email.indexOf('@') > 0 ? email.indexOf('@') : email.length());
        }
        base = base.replaceAll("[^A-Za-z0-9_.-]", "_");
        if ( base.length() > 40 ) {
            base = base.substring(0, 40);
        }
        String candidate = base;
        for ( int i = 1; this.count(new QueryWrapper<User>().eq("username", candidate)) > 0; i++ ) {
            candidate = base + "_" + i;
        }
        return candidate;
    }

    @Override
    public UserProfileDTO findByEmail(String email) {
        if ( !GenericUtils.ofNullable(email) ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), "The parameter cannot be empty.");
        }
        QueryWrapper<User> queryWrapper = new QueryWrapper<>();
        queryWrapper.eq("email", email)
                .eq("deleted", false);
        User user = this.getOne(queryWrapper);
        if ( user == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The user does not exist.");
        }
        return new UserProfileDTO(user);
    }

    @Override
    public Boolean updateUserProfile(String username, UpdateUserProfileDTO updateUserProfileDTO, boolean isSuperadmin) {
        QueryWrapper<User> queryWrapper = new QueryWrapper<>();
        queryWrapper.eq("username", username)
                .eq("deleted", false);
        User user = this.getOne(queryWrapper);
        if ( user == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), "The user does not exist.");
        }
        if ( GenericUtils.ofNullable(updateUserProfileDTO.getOldPassword()) || GenericUtils.ofNullable(updateUserProfileDTO.getNewPassword()) ) {
            IdentityProof proof = new IdentityProof(null, updateUserProfileDTO.getPasskey());
            // An account that only has a passkey confirms its first password with it
            boolean firstPassword = ( user.getPassword() == null || user.getPassword().isEmpty() )
                    && ( passkeyService.rpId() == null || passkeyService.count(user.getId()) == 0 );
            if ( !isSuperadmin && proof.usesPasskey() ) {
                identityVerifier.verify(user, proof);
                user.setPassword(AuthUtils.encryptPassword(updateUserProfileDTO.getNewPassword()));
            } else if ( isSuperadmin || AuthUtils.matchesPassword(updateUserProfileDTO.getOldPassword(), user.getPassword()) || firstPassword ) {
                user.setPassword(AuthUtils.encryptPassword(updateUserProfileDTO.getNewPassword()));
            } else {
                throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), "The old password is incorrect.");
            }
        }
        if ( GenericUtils.ofNullable(updateUserProfileDTO.getDisplayName()) ) {
            user.setDisplayName(updateUserProfileDTO.getDisplayName());
        }
        if ( GenericUtils.ofNullable(updateUserProfileDTO.getEmail()) ) {
            user.setEmail(updateUserProfileDTO.getEmail());
        }
        if ( isSuperadmin && Boolean.TRUE.equals(updateUserProfileDTO.getRemovePasskeys()) ) {
            passkeyService.removeAll(user.getId());
        }
        user.setModifiedAt(LocalDateTime.now());
        return this.updateById(user);
    }

    //////////////////////////////////////////////////
    // The following is the admin/superadmin method //
    //////////////////////////////////////////////////


    @Override
    public PageDTO<UserProfileDTO> getUsers(String keyword, Integer role, Integer page, Integer limit, Boolean isAsc, String orderBy) {
        Page<User> userPage = new Page<>(page, limit);
        Page<User> resultPage = null;
        QueryWrapper<User> userQueryWrapper = new QueryWrapper<>();
        QueryUtils.users(userQueryWrapper, keyword, role, isAsc, orderBy);
        resultPage = this.page(userPage, userQueryWrapper);
        return new PageDTO<>(resultPage.getTotal(),
                resultPage.getRecords().stream().map(UserProfileDTO::new).toList());
    }

    @Override
    public UserProfileDTO createUser(CreateUserDTO createUserDTO) throws Exception {
        if ( !GenericUtils.allOfNullable(createUserDTO) ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), "The parameter of the entity cannot be null.");
        }
        checkRole(createUserDTO.getRole());
        User user = createUserDTO.toUser();
        if ( this.save(user) ) {
            return new UserProfileDTO(user);
        }
        QueryWrapper<User> userQueryWrapper = new QueryWrapper<>();
        userQueryWrapper.eq("username", createUserDTO.getUsername())
                        .eq("deleted", true);
        User exist = this.getOne(userQueryWrapper);
        if ( exist != null ) {
            if ( createUserDTO.getUsername().length() > 14 ) {
                throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), "The username is too long.");
            }
            exist = createUserDTO.updateUser(exist);
            if ( this.updateById(exist) ) {
                return new UserProfileDTO(exist);
            }
        }
        throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), "The user already exists.");
    }

    private static void checkRole(Integer role) {
        if ( role == null
                || role < AccountTypeConstant.USER.getAccountType()
                || role > AccountTypeConstant.SUPERADMIN.getAccountType() ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), "Invalid role: " + role);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    @Override
    public Boolean createUsers(List<CreateUserDTO> createUserDTOs) throws Exception {
        // 1. Parameter verification
        for (CreateUserDTO dto : createUserDTOs) {
            if ( !GenericUtils.allOfNullable(dto) ) {
                throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), "The parameter of the entity cannot be null.");
            }
            checkRole(dto.getRole());
        }

        // 2. Pre-check username existence
        List<String> usernames = createUserDTOs.stream()
                .map(CreateUserDTO::getUsername)
                .toList();

        // 3. Check for users that exist normally
        QueryWrapper<User> existsCheck = new QueryWrapper<>();
        existsCheck.in("username", usernames)
                .eq("deleted", false);
        List<User> existingUsers = list(existsCheck);
        if (!existingUsers.isEmpty()) {
            log.error("The following users already exist: {}", existingUsers.stream().map(User::getUsername).toList());
            throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(),
                    "The following users already exist: " + existingUsers.stream().map(User::getUsername).toList());
        }

        // 4. Check deleted users (for update)
        QueryWrapper<User> deletedCheck = new QueryWrapper<>();
        deletedCheck.in("username", usernames)
                .eq("deleted", true);
        List<User> deletedUsers = list(deletedCheck);
        Map<String, User> deletedUserMap = deletedUsers.stream()
                .collect(Collectors.toMap(User::getUsername, user -> user));

        // 5. Process user data
        List<User> usersToInsert = new ArrayList<>();
        List<User> usersToUpdate = new ArrayList<>();

        for (CreateUserDTO dto : createUserDTOs) {
            User existingDeletedUser = deletedUserMap.get(dto.getUsername());
            if  ( dto.getUsername().length() > 14 ) {
                throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), "The username is too long.");
            }
            if (existingDeletedUser != null) {
                // Cover deleted users
                User updateUser = dto.updateUser(existingDeletedUser);
                usersToUpdate.add(updateUser);
            } else {
                // New users
                User newUser = dto.toUser();
                usersToInsert.add(newUser);
            }
        }

        // 6. Batch insert new users
        BatchProcessingUtils.batchProcess(usersToInsert, BATCH_SIZE, this::saveBatch);

        // 7. Batch update deleted users
        BatchProcessingUtils.batchProcess(usersToUpdate, BATCH_SIZE, this::updateBatchById);
        return true;
    }

    @Override
    public Boolean updateUserRole(UpdateRoleDTO updateRoleDTO, String requestUser) throws Exception {
        if ( !GenericUtils.allOfNullable(updateRoleDTO) ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), "The parameter of the entity cannot be empty.");
        }
        if (Objects.equals( updateRoleDTO.getUsername(), requestUser ) ) {
            throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(), "You cannot modify your own role.");
        }
        QueryWrapper<User> userQueryWrapper = new QueryWrapper<>();
        userQueryWrapper.eq("username", updateRoleDTO.getUsername())
                        .eq("deleted", false);
        User user = this.getOne(userQueryWrapper);
        if ( user == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), "The user does not exist.");
        }
        user.setRole(updateRoleDTO.getRole());
        user.setModifiedAt(LocalDateTime.now());
        boolean ok = this.updateById(user);
        if ( ok ) {
            endSessionsOf(List.of(user), false);
        }
        return ok;
    }

    @Transactional(rollbackFor = Exception.class)
    @Override
    public Boolean updateUsersRole(List<UpdateRoleDTO> updateRoleDTOs, String requestUser) throws Exception {
        // 1. Parameter verification
        for ( UpdateRoleDTO updateRoleDTO : updateRoleDTOs ) {
            if ( !GenericUtils.allOfNullable(updateRoleDTO) ) {
                throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), "The parameter of the entity cannot be empty.");
            }
            if ( Objects.equals( updateRoleDTO.getUsername(), requestUser ) ) {
                throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(), "You cannot modify your own role.");
            }
            if ( updateRoleDTO.getRole() < AccountTypeConstant.USER.getAccountType() || updateRoleDTO.getRole() > AccountTypeConstant.SUPERADMIN.getAccountType() ) {
                throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), "Invalid role: " + updateRoleDTO.getRole());
            }
        }

        // 2. Check for users that exist normally
        QueryWrapper<User> existCheck = new QueryWrapper<>();
        existCheck.in("username", updateRoleDTOs.stream().map(UpdateRoleDTO::getUsername).toList())
                .eq("deleted", false);
        List<User> existingUsers = list(existCheck);
        Set<String> existingUsernames = existingUsers.stream()
                .map(User::getUsername)
                .collect(Collectors.toSet());

        // 3. Check if all usernames exist
        for ( UpdateRoleDTO updateRoleDTO : updateRoleDTOs ) {
            if ( !existingUsernames.contains(updateRoleDTO.getUsername()) ) {
                log.error("The following users do not exist: {}", updateRoleDTO.getUsername());
                throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(),
                        "The following users do not exist: " + updateRoleDTO.getUsername());
            }
        }

        // 4. Process user data
        List<User> userBatchList = updateRoleDTOs.stream()
                .map(updateRoleDTO -> {
                    User user = new User();
                    user.setUsername(updateRoleDTO.getUsername());
                    user.setRole(updateRoleDTO.getRole());
                    user.setModifiedAt(LocalDateTime.now());
                    return user;
                })
                .toList();

        // 5. Batch update, grouped by target role
        Map<Integer, List<User>> usersByRole = userBatchList.stream()
                .collect(Collectors.groupingBy(User::getRole));
        for ( Map.Entry<Integer, List<User>> entry : usersByRole.entrySet() ) {
            BatchProcessingUtils.batchProcess(entry.getValue(), BATCH_SIZE, (users) -> {
                List<String> batchUsernames = users.stream()
                        .map(User::getUsername)
                        .toList();

                UpdateWrapper<User> uw = new UpdateWrapper<>();
                uw.in("username", batchUsernames)
                        .eq("deleted", false)
                        .set("role", entry.getKey())
                        .set("modified_at", LocalDateTime.now());

                return update(uw);
            });
        }
        endSessionsOf(this.list(new QueryWrapper<User>().in("username",
                updateRoleDTOs.stream().map(UpdateRoleDTO::getUsername).toList())), false);
        return true;
    }

    @Override
    public Boolean deleteUser(String username, String requestUser) {
        if ( !GenericUtils.ofNullable(username) ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), "The parameter cannot be empty.");
        }
        if ( Objects.equals( username, requestUser ) ) {
            throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(), "You cannot delete your own account.");
        }
        QueryWrapper<User> userQueryWrapper = new QueryWrapper<>();
        userQueryWrapper.eq("username", username)
                        .eq("deleted", false);
        User user = this.getOne(userQueryWrapper);
        if ( user == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), "The user does not exist.");
        }
        user.setDeleted(true);
        user.setModifiedAt(LocalDateTime.now());
        boolean ok = this.updateById(user);
        if ( ok ) {
            endSessionsOf(List.of(user), true);
        }
        return ok;
    }

    @Transactional(rollbackFor = Exception.class)
    @Override
    public Boolean deleteUsers(List<String> usernames, String requestUser) {
        // 1. Parameter verification
        for ( String username : usernames ) {
            if ( !GenericUtils.ofNullable(username) ) {
                throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), "The user does not exist.");
            }
            if ( Objects.equals( username, requestUser ) ) {
                throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(), "You cannot delete your own account.");
            }
        }

        // 2. Check user existence
        QueryWrapper<User> existsCheck = new QueryWrapper<>();
        existsCheck.in("username", usernames)
                .eq("deleted", false);
        List<User> existingUsers = list(existsCheck);
        Set<String> existingUsernames = existingUsers.stream()
                .map(User::getUsername)
                .collect(Collectors.toSet());

        // 3. Check if all usernames exist
        for (String username : usernames) {
            if (!existingUsernames.contains(username)) {
                log.error("User {} Does not exist.", username);
                throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(),
                        "User " + username + " Does not exist.");
            }
        }

        // 4. Convert the username to a User object (only the username field is required).
        List<User> userBatchList = usernames.stream()
                .map(username -> {
                    User u = new User();
                    u.setUsername(username);
                    return u;
                })
                .collect(Collectors.toList());

        // 5. Batch delete users
        BatchProcessingUtils.batchProcess(userBatchList, BATCH_SIZE, (users) -> {
            List<String> batchUsernames = users.stream()
                    .map(User::getUsername)
                    .collect(Collectors.toList());

            UpdateWrapper<User> uw = new UpdateWrapper<>();
            uw.in("username", batchUsernames)
                    .eq("deleted", false)
                    .set("deleted", true)
                    .set("modified_at", LocalDateTime.now());

            return update(uw);
        });

        endSessionsOf(this.list(new QueryWrapper<User>().in("username", usernames)), true);
        return true;
    }

    @Override
    public Long countAllUser(Integer role) {
        if (
                role == AccountTypeConstant.USER.getAccountType() ||
                role == AccountTypeConstant.ADMIN.getAccountType() ||
                role == AccountTypeConstant.SUPERADMIN.getAccountType()
        ) {
            QueryWrapper<User> userQueryWrapper = new QueryWrapper<>();
            userQueryWrapper.eq("role", role);
            return count(userQueryWrapper);
        } else {
            return count();
        }
    }
}
