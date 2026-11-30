package com.gregperlinli.certvault.service.interfaces;

import com.baomidou.mybatisplus.spring.service.IService;
import com.gregperlinli.certvault.domain.dto.ApiTokenDTO;
import com.gregperlinli.certvault.domain.dto.CreateApiTokenDTO;
import com.gregperlinli.certvault.domain.dto.CreatedApiTokenDTO;
import com.gregperlinli.certvault.domain.dto.PageDTO;
import com.gregperlinli.certvault.domain.entities.ApiToken;
import com.gregperlinli.certvault.security.CertVaultAuthenticationToken;

/**
 * API Token Service
 *
 * @author gregPerlinLi
 * @since 2026-11-30
 */
public interface IApiTokenService extends IService<ApiToken> {

    /**
     * Create an API token for a user
     *
     * @param username owner
     * @param dto      request
     * @return created token, including the plaintext value
     */
    CreatedApiTokenDTO createToken(String username, CreateApiTokenDTO dto);

    /**
     * List API tokens
     *
     * @param username owner, null for all users
     * @param page     page
     * @param limit    limit
     * @return tokens
     */
    PageDTO<ApiTokenDTO> listTokens(String username, Integer page, Integer limit);

    /**
     * Revoke an API token
     *
     * @param username owner, null to revoke regardless of owner
     * @param uuid     token UUID
     * @return whether the token was revoked
     */
    boolean revokeToken(String username, String uuid);

    /**
     * Revoke all API tokens of a user
     *
     * @param uid user ID
     */
    void revokeUserTokens(Integer uid);

    /**
     * Authenticate a request with an API token
     *
     * @param rawToken token plaintext
     * @return authentication, or null when the token is invalid
     */
    CertVaultAuthenticationToken authenticate(String rawToken);
}
