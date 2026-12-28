package com.gregperlinli.certvault.service.interfaces;

import com.gregperlinli.certvault.domain.dto.*;
import com.gregperlinli.certvault.domain.entities.Ca;
import com.baomidou.mybatisplus.spring.service.IService;

/**
 * <p>
 * CA列表 服务类
 * </p>
 *
 * @author gregPerlinLi
 * @since 2025-03-03
 */
public interface ICaService extends IService<Ca> {

    /**
     * Get ca certificates
     *
     * @param keyword search keyword
     * @param filter  list filters
     * @param owner   owner of the ca certificates
     * @param page    page number
     * @param limit   page size
     * @param isAsc   ascending or descending
     * @param orderBy order by
     * @return ca certificates info
     */
    PageDTO<CaInfoDTO> getCas(String keyword, CertFilter filter, String owner, Integer page, Integer limit, Boolean isAsc, String orderBy);

    /**
     * Get all CA bindings of a user
     *
     * @param keyword  search keyword
     * @param filter  list filters
     * @param username username
     * @param page     page number
     * @param limit    page size
     * @param isAsc    ascending or descending
     * @param orderBy  order by
     * @return CA binding information
     */
    PageDTO<CaInfoDTO> getBoundCas(String keyword, CertFilter filter, String username, Integer page, Integer limit, Boolean isAsc, String orderBy);

    /**
     * Get all users bound to a CA
     *
     * @param keyword search keyword
     * @param role    role filter, null for all
     * @param uuid    ca certificate uuid
     * @param owner   owner of the ca certificate
     * @param page    page number
     * @param limit   page size
     * @param isAsc   ascending or descending
     * @param orderBy order by
     * @return user information
     */
    PageDTO<UserProfileDTO> getBoundUsers(String keyword, Integer role, String uuid, String owner, Integer page, Integer limit, Boolean isAsc, String orderBy);

    /**
     * Get all users not bound to a CA
     *
     * @param keyword search keyword
     * @param role    role filter, null for all
     * @param uuid    ca certificate uuid
     * @param owner   owner of the ca certificate
     * @param page    page number
     * @param limit   page size
     * @param isAsc   ascending or descending
     * @param orderBy order by
     * @return user information
     */
    PageDTO<UserProfileDTO> getNotBoundUsers(String keyword, Integer role, String uuid, String owner, Integer page, Integer limit, Boolean isAsc, String orderBy);

    /**
     * Get ca certificate
     *
     * @param uuid ca certificate uuid
     * @param owner owner of the ca certificate
     * @return ca certificate
     */
    String getCaCert(String uuid, String owner);

    /**
     * Get ca certificate chain
     *
     * @param uuid ca certificate uuid
     * @param owner owner of the ca certificate
     * @param needRootCa whether to include root ca
     * @param anchor root the chain ends at, null for the default chain
     * @return ca certificate chain
     */
    String getCaCertChain(String uuid, String owner, Boolean needRootCa, String anchor) throws Exception;

    /**
     * Valid chains of a CA, one per root
     */
    java.util.List<com.gregperlinli.certvault.domain.dto.ChainDTO> getCaChains(String uuid, String owner) throws Exception;

    /**
     * Get ca private key
     *
     * @param uuid              ca certificate uuid
     * @param proof             password or passkey of the user
     * @param owner             owner of the ca private key
     * @return ca private key
     * @throws Exception decryption error
     */
    String getCaPrivKey(String uuid, com.gregperlinli.certvault.security.IdentityProof proof, String owner) throws Exception;

    /**
     * Update ca comment
     *
     * @param uuid ca certificate uuid
     * @param owner owner of the ca certificate
     * @param comment new comment
     * @return true if update successfully
     */
    Boolean updateCaComment(String uuid, String owner, String comment);

    /**
     * Modify ca availability
     *
     * @param uuid ca certificate uuid
     * @param owner owner of the ca certificate
     * @return the new ca availability
     */
    Boolean modifyCaAvailability(String uuid, String owner);

    /**
     * Import an existing ca certificate
     *
     * @param importCertDTO ca certificate info
     * @param owner        owner of the new ca certificate
     * @return new ca certificate info
     * @throws Exception encryption error
     */
    ResponseCaDTO importCa(ImportCertDTO importCertDTO, String owner) throws Exception;

    /**
     * Request new ca certificate
     *
     * @param requestCertDTO new ca certificate info
     * @param owner        owner of the new ca certificate
     * @return new ca certificate info
     * @throws Exception encryption error
     */
    ResponseCaDTO requestCa(RequestCertDTO requestCertDTO, String owner) throws Exception;

    /**
     * Renew an existing ca certificate
     *
     * @param oldCaUuid old ca certificate uuid
     * @param expiry new expiry date
     * @param owner owner of the new ca certificate
     * @return renewed ca certificate info
     * @throws Exception decryption error
     */
    ResponseCaDTO renewCa(String oldCaUuid, Integer expiry, String owner) throws Exception;

    /**
     * Delete an existing ca certificate
     *
     * @param uuid ca certificate uuid
     * @param owner owner of the ca certificate
     * @return true if delete successfully
     */
    Boolean deleteCa(String uuid, String owner);

    /**
     * Revoke an intermediate CA: every version of it goes on its parent's CRL, and it can no longer issue.
     * Allowed for the owner of the parent CA, the owner of the CA, and superadmins.
     *
     * @return serial numbers newly put on the CRL
     */
    java.util.List<String> revokeCa(String uuid, String owner, int reason, java.time.LocalDateTime invalidityDate);

    /**
     * Count ca certificates
     *
     * @param owner owner of the ca certificates
     * @param status ca certificates status: 0 - unavailable 1 - available -1 - not query
     * @return ca certificates count
     */
    Long countCa(String owner, Integer status);

    /**
     * Count all ca certificates
     *
     * @param status ca certificates status: 0 - unavailable 1 - available -1 - not query
     * @return ca certificates count
     */
    Long countAllCa(Integer status);


    /**
     * Platform CAs for certificate chain analysis. Every CA is matched, but its UUID and comment are only
     * disclosed when the user owns it, is bound to it while it is enabled, or is a superadmin.
     *
     * @param username current user
     * @return lookup that loads the CAs on first use
     */
    com.gregperlinli.certvault.certificate.PlatformCaLookup platformCaLookup(String username);
}
