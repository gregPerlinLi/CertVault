package com.gregperlinli.certvault.service.interfaces;

import com.gregperlinli.certvault.domain.dto.*;
import com.gregperlinli.certvault.domain.entities.User;
import com.baomidou.mybatisplus.spring.service.IService;

import java.util.List;
import java.util.Map;

/**
 * <p>
 * 用户 服务类
 * </p>
 *
 * @author gregPerlinLi
 * @since 2025-03-03
 */
public interface IUserService extends IService<User> {

    //////////////////////////////////////////////////
    //   The following is the general user method   //
    //////////////////////////////////////////////////

    /**
     * Verify the password of an account
     *
     * @param account account (can be username or email)
     * @param password password
     * @return user, or null when the credentials are invalid
     */
    User authenticate(String account, String password);

    /**
     * Get user profile
     *
     * @param username username
     */
    UserProfileDTO getOwnProfile(String username);

    /**
     * Resolve the local user of an external (OIDC / OAuth2) identity, linking or creating it when necessary
     *
     * @param provider          provider registration ID
     * @param subject           stable subject of the user at the provider
     * @param email             email address
     * @param emailVerified     whether the provider verified the email address
     * @param preferredUsername preferred username
     * @param displayName       display name
     * @return user
     */
    User resolveExternalUser(String provider, String subject, String email, boolean emailVerified,
                             String preferredUsername, String displayName);

    /**
     * Find user by email
     *
     * @param email email address
     * @return user profile
     */
    UserProfileDTO findByEmail(String email);

    /**
     * update user profile
     *
     * @param username 用户名
     * @param updateUserProfileDTO 更新用户信息DTO
     * @param isSuperadmin 是否为超级管理员
     * @param currentSession 发起请求的会话，修改密码后保留；为空时结束全部会话
     */
    Boolean updateUserProfile(String username, UpdateUserProfileDTO updateUserProfileDTO, boolean isSuperadmin,
                              String currentSession);

    //////////////////////////////////////////////////
    // The following is the admin/superadmin method //
    //////////////////////////////////////////////////

    /**
     * Get all users
     *
     * @param keyword search keyword
     * @param role    role filter, null for all
     * @param page    page
     * @param limit   limit
     * @param isAsc   ascending or descending
     * @param orderBy the order by field
     * @return user profile list
     */
    PageDTO<UserProfileDTO> getUsers(String keyword, Integer role, Integer page, Integer limit, Boolean isAsc, String orderBy);

    /**
     * Create user
     *
     * @param createUserDTO create user DTO
     * @return user profile
     * @throws Exception if the parameter of the entity is null or ths user is already exists
     */
    UserProfileDTO createUser(CreateUserDTO createUserDTO) throws Exception;

    /**
     * Create multiple users
     *
     * @param createUserDTOs create user DTOs
     * @return create result
     * @throws Exception if the parameter of the entity is null or ths user is already exists
     */
    Boolean createUsers(List<CreateUserDTO> createUserDTOs) throws Exception;

    /**
     * Update user role
     *
     * @param updateRoleDTO update role DTO
     * @param requestUser request user
     * @return update result
     * @throws Exception if the parameter of the entity is null or ths user is already exists
     */
    Boolean updateUserRole(UpdateRoleDTO updateRoleDTO, String requestUser) throws Exception;

    /**
     * Update multiple users role
     *
     * @param updateRoleDTOs update role DTOs
     * @param requestUser request user
     * @return update result
     * @throws Exception if the parameter of the entity is null or ths user is already exists
     */
    Boolean updateUsersRole(List<UpdateRoleDTO> updateRoleDTOs, String requestUser) throws Exception;

    /**
     * Delete user
     *
     * @param username    username
     * @param requestUser request user
     * @return delete result
     */
    Boolean deleteUser(String username, String requestUser);

    /**
     * Delete multiple users
     *
     * @param usernames   usernames
     * @param requestUser request user
     * @return delete result
     */
    Boolean deleteUsers(List<String> usernames, String requestUser);

    /**
     * Count all users
     *
     * @param role role of the user (0: all user, 1: user, 2: admin, 3: superadmin)
     * @return count result
     */
    Long countAllUser(Integer role);

}
