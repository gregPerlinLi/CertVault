package com.gregperlinli.certvault.service.interfaces;

import java.time.LocalDateTime;

import com.gregperlinli.certvault.domain.dto.*;
import com.gregperlinli.certvault.domain.entities.Certificate;
import com.baomidou.mybatisplus.spring.service.IService;

/**
 * SSL Certificate Service
 *
 * @author gregPerlinLi
 * @since 2025-03-03
 */
public interface ICertificateService extends IService<Certificate> {

    /**
     * Get own SSL Certificates
     *
     * @param keyword Search keyword
     * @param filter  list filters
     * @param owner   Owner of the Certificate
     * @param page    Page number
     * @param limit   Number of certificates per page
     * @param isAsc   Ascending or descending
     * @param orderBy Order by field
     * @return {@link PageDTO<CertificateDetailsDTO>}
     */
    PageDTO<CertInfoDTO> getCertificates(String keyword, CertFilter filter, String owner, Integer page, Integer limit, Boolean isAsc, String orderBy);

    /**
     * Get SSL Certificate
     *
     * @param uuid   Certificate UUID
     * @param owner  Owner of the Certificate
     * @return {@link String} BASE64 SSL Certificate
     */
    String getCertificateCert(String uuid, String owner);

    /**
     * Get SSL Certificate Chain
     *
     * @param uuid  Certificate UUID
     * @param owner Owner of the Certificate
     * @param needRootCa  Whether to include the root CA certificate
     * @param anchor root the chain ends at, null for the default chain
     * @return {@link String} BASE64 SSL Certificate Chain
     */
    String getCertificateCertChain(String uuid, String owner, Boolean needRootCa, String anchor) throws Exception;

    /**
     * Valid chains of a certificate, one per root
     */
    java.util.List<com.gregperlinli.certvault.domain.dto.ChainDTO> getCertificateChains(String uuid, String owner) throws Exception;

    /**
     * Get SSL Certificate Private Key
     *
     * @param uuid              Certificate UUID
     * @param proof             password or passkey of the user
     * @param owner             Owner of the Certificate
     * @return {@link String} BASE64 SSL Certificate Private Key
     * @throws Exception Decryption error
     */
    String getCertificatePrivkey(String uuid, com.gregperlinli.certvault.security.IdentityProof proof, String owner) throws Exception;

    /**
     * Get the private key of an SSL certificate without the password check, for callers that verified the user
     * another way (one-time download links)
     *
     * @param uuid  certificate uuid
     * @param owner username, under the same ownership rules as {@link #getCertificatePrivkey}
     * @return Base64 of the PEM private key
     */
    /**
     * Private key of a certificate the user owns; managing it or its CA is not enough
     */
    String getOwnCertificatePrivkey(String uuid, String owner) throws Exception;

    String getCertificatePrivkeyOf(String uuid, String owner) throws Exception;

    /**
     * Update SSL Certificate Comment
     *
     * @param uuid              Certificate UUID
     * @param comment           Comment
     * @param owner             Owner of the Certificate
     * @return {@link Boolean}
     */
    Boolean updateCertComment(String uuid, String comment, String owner);

    /**
     * Request a SSL Certificate
     *
     * @param requestCertDTO Certificate Request DTO
     * @param owner          Owner of the Certificate
     * @return {@link ResponseCertDTO}
     * @throws Exception
     */
    ResponseCertDTO requestCert(RequestCertDTO requestCertDTO, String owner) throws Exception;

    /**
     * Renew a SSL Certificate
     *
     * @param oldCertUuid Certificate UUID
     * @param expiry      Expiration time
     * @param owner       Owner of the Certificate
     * @return {@link ResponseCertDTO}
     * @throws Exception e exception
     */
    ResponseCertDTO renewCert(String oldCertUuid, Integer expiry, String owner) throws Exception;

    /**
     * Renew a certificate, optionally revoking the version it replaces (reason: superseded)
     */
    ResponseCertDTO renewCert(String oldCertUuid, Integer expiry, String owner, Boolean revokeOld) throws Exception;

    /**
     * Delete a SSL Certificate
     *
     * @param uuid  Certificate UUID
     * @param owner Owner of the Certificate
     * @return {@link Boolean}
     */
    Boolean deleteCert(String uuid, String owner);

    /**
     * Delete a certificate, revoking it first when it has not expired yet
     *
     * @param revokeReason RFC 5280 reason code, or {@code null} to delete without revoking
     */
    Boolean deleteCert(String uuid, String owner, Integer revokeReason);

    /**
     * Revoke an SSL certificate; same permission as deleting it
     *
     * @return serial numbers newly put on the CRL
     */
    java.util.List<String> revokeCert(String uuid, String owner, int reason, LocalDateTime invalidityDate,
                                      boolean allVersions);

    /**
     * Count SSL Certificates
     *
     * @param owner Owner of the Certificate
     * @return {@link Long}
     */
    Long countCertificates(String owner);

    /**
     * Count All SSL Certificates
     *
     * @return {@link Long}
     */
    Long countAllCertificates();

    /**
     * Count how many certificates have been signed by the specified CA certificate.
     *
     * @param owner owner of the ca certificates
     * @param uuid ca certificate uuid
     * @param caOrSsl true if count ca certificates, false if count ssl certificates
     * @return ca certificates count
     */
    Long countCaSigned(String owner, String uuid, Boolean caOrSsl);

}
