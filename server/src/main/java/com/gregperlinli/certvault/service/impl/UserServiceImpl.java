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
import org.springframework.transaction.annotation.Isolation;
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

    @Resource
    @Lazy
    com.gregperlinli.certvault.service.GroupService groupService;

    /**
     * End the sessions of users whose role or status changed, so the change takes effect immediately
     */
    private void endSessionsOf(List<User> users, boolean revokeApiTokens) {
        for ( User u : users ) {
            authSessionService.revokeUserSessions(u.getId());
            if ( revokeApiTokens ) {
                apiTokenService.revokeUserTokens(u.getId());
                oauthGrantService.revokeUser(u.getId());
                passkeyService.removeAll(u.getId());
            }
        }
    }

    private UserProfileDTO withGroups(UserProfileDTO profile, User user, Map<Integer, List<String>> groups) {
        profile.setGroups(groups.getOrDefault(user.getId(), List.of()));
        return profile;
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
            return withGroups(new UserProfileDTO(user), user, groupService.groupNames(List.of(user.getId())));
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
            List<User> matches = this.list(withEmail(List.of(email)));
            if ( matches.size() > 1 ) {
                throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(),
                        "Several accounts use this email address. Ask a superadmin to correct them.");
            }
            user = matches.isEmpty() ? null : matches.getFirst();
            // Whoever changed it may have entered somebody else's address
            if ( user != null && Boolean.FALSE.equals(user.getEmailConfirmed()) ) {
                throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(),
                        "An account uses this email address, but it has not been confirmed. Ask a superadmin to confirm it.");
            }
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
            user.setEmailConfirmed(true);
            user.setDisplayName(displayName == null || displayName.isBlank() ? user.getUsername() : displayName);
            user.setRole(AccountTypeConstant.USER.getAccountType());
            user.setOwnRole(user.getRole());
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

    /** Accounts with one of these email addresses, whatever their case */
    private static QueryWrapper<User> withEmail(Collection<String> emails) {
        return new QueryWrapper<User>().eq("deleted", false)
                .in("LOWER(email)", emails.stream().map(e -> e.toLowerCase(Locale.ROOT)).toList());
    }

    private static ParamValidateException emailTaken(String email) {
        return new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(),
                "The email address is already used by another account: " + email);
    }

    /**
     * Refuse usernames of deleted accounts: their certificates, private keys and CAs still belong to them
     */
    private void checkNotDeleted(List<String> usernames) {
        List<String> deleted = this.list(new QueryWrapper<User>().in("username", usernames).eq("deleted", true))
                .stream().map(User::getUsername).toList();
        if ( !deleted.isEmpty() ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(),
                    "The following usernames belong to deleted accounts and cannot be used again: " + deleted);
        }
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
    public Boolean updateUserProfile(String username, UpdateUserProfileDTO updateUserProfileDTO, boolean isSuperadmin,
                                     String currentSession) {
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
            String email = updateUserProfileDTO.getEmail();
            if ( !email.equalsIgnoreCase(user.getEmail()) ) {
                if ( this.exists(withEmail(List.of(email)).ne("id", user.getId())) ) {
                    throw emailTaken(email);
                }
                user.setEmailConfirmed(false);
            }
            if ( isSuperadmin ) {
                user.setEmailConfirmed(true);
            }
            user.setEmail(email);
        }
        if ( isSuperadmin && Boolean.TRUE.equals(updateUserProfileDTO.getRemovePasskeys()) ) {
            passkeyService.removeAll(user.getId());
        }
        user.setModifiedAt(LocalDateTime.now());
        // Not written: they may have changed since they were read
        user.setRole(null);
        user.setOwnRole(null);
        boolean ok = this.updateById(user);
        if ( ok && GenericUtils.ofNullable(updateUserProfileDTO.getNewPassword()) ) {
            // Whoever knew the old password must not stay signed in
            authSessionService.revokeUserSessions(user.getId(), currentSession);
        }
        if ( ok && isSuperadmin && Boolean.TRUE.equals(updateUserProfileDTO.getRevokeTokens()) ) {
            apiTokenService.revokeUserTokens(user.getId());
            oauthGrantService.revokeUser(user.getId());
        }
        return ok;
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
        Map<Integer, List<String>> groups = groupService.groupNames(resultPage.getRecords().stream().map(User::getId).toList());
        return new PageDTO<>(resultPage.getTotal(),
                resultPage.getRecords().stream().map(u -> withGroups(new UserProfileDTO(u), u, groups)).toList());
    }

    @Override
    public UserProfileDTO createUser(CreateUserDTO createUserDTO) throws Exception {
        if ( !GenericUtils.allOfNullable(createUserDTO) ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), "The parameter of the entity cannot be null.");
        }
        checkRole(createUserDTO.getRole());
        String username = createUserDTO.getUsername();
        checkNotDeleted(List.of(username));
        if ( this.exists(new QueryWrapper<User>().eq("username", username)) ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), "The user already exists.");
        }
        if ( this.exists(withEmail(List.of(createUserDTO.getEmail()))) ) {
            throw emailTaken(createUserDTO.getEmail());
        }
        User user = createUserDTO.toUser();
        this.save(user);
        return new UserProfileDTO(user);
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

        checkNotDeleted(usernames);

        // 4. Email addresses are unique, within the list too
        Set<String> emails = new HashSet<>();
        for ( CreateUserDTO dto : createUserDTOs ) {
            if ( !emails.add(dto.getEmail().toLowerCase(Locale.ROOT)) ) {
                throw emailTaken(dto.getEmail());
            }
            if ( dto.getUsername().length() > 14 ) {
                throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), "The username is too long.");
            }
        }
        List<User> sameEmail = emails.isEmpty() ? List.of() : this.list(withEmail(emails));
        if ( !sameEmail.isEmpty() ) {
            throw emailTaken(String.join(", ", sameEmail.stream().map(User::getEmail).toList()));
        }

        // 5. Batch insert
        BatchProcessingUtils.batchProcess(createUserDTOs.stream().map(CreateUserDTO::toUser).toList(), BATCH_SIZE, this::saveBatch);
        return true;
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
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
        checkRole(updateRoleDTO.getRole());
        boolean ok = this.update(new UpdateWrapper<User>().eq("id", user.getId())
                .set("own_role", updateRoleDTO.getRole()).set("modified_at", LocalDateTime.now()));
        if ( ok ) {
            groupService.refreshRoles(List.of(user.getId()));
            endSessionsOf(List.of(user), false);
        }
        return ok;
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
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
                        .set("own_role", entry.getKey())
                        .set("modified_at", LocalDateTime.now());

                return update(uw);
            });
        }
        groupService.refreshRoles(existingUsers.stream().map(User::getId).toList());
        endSessionsOf(existingUsers, false);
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
            groupService.forget(List.of(user.getId()));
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

        groupService.forget(existingUsers.stream().map(User::getId).toList());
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
