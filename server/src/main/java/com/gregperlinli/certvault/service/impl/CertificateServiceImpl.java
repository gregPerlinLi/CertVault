package com.gregperlinli.certvault.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.gregperlinli.certvault.certificate.SslCertGenerator;
import com.gregperlinli.certvault.constant.AccountTypeConstant;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.dto.*;
import com.gregperlinli.certvault.domain.entities.*;
import com.gregperlinli.certvault.domain.exception.LoginException;
import com.gregperlinli.certvault.domain.exception.ParamValidateException;
import com.gregperlinli.certvault.mapper.CaMapper;
import com.gregperlinli.certvault.mapper.CertificateMapper;
import com.gregperlinli.certvault.service.interfaces.ICaBindingService;
import com.gregperlinli.certvault.service.interfaces.ICaService;
import com.gregperlinli.certvault.service.RevocationService;
import com.gregperlinli.certvault.service.interfaces.ICertificateService;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.gregperlinli.certvault.service.interfaces.IUserService;
import com.gregperlinli.certvault.utils.AuthUtils;
import com.gregperlinli.certvault.utils.EncryptAndDecryptUtils;
import com.gregperlinli.certvault.utils.QueryUtils;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * SSL Certificate Service Implementation Class
 *
 * @author gregPerlinLi
 * @since 2025-03-03
 */
@Service
public class CertificateServiceImpl extends ServiceImpl<CertificateMapper, Certificate> implements ICertificateService {

    @Resource
    RevocationService revocationService;

    @Resource
    com.gregperlinli.certvault.certificate.PkiExtensions pkiExtensions;

    @Resource
    IUserService userService;

    @Resource
    ICaService caService;

    @Resource
    ICaBindingService caBindingService;

    @Resource
    CaMapper caMapper;

    @Override
    public PageDTO<CertInfoDTO> getCertificates(String keyword, CertFilter filter, String owner, Integer page, Integer limit, Boolean isAsc, String orderBy) {
        Page<Certificate> certificatePage = new Page<>(page, limit);
        Page<Certificate> resultPage;
        QueryWrapper<User> userQueryWrapper = new QueryWrapper<>();
        userQueryWrapper.eq("username", owner)
                        .eq("deleted", false);
        User user = userService.getOne(userQueryWrapper);
        if ( user == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The user does not exist.");
        }
        QueryWrapper<Certificate> certificateQueryWrapper = new QueryWrapper<>();
        certificateQueryWrapper.eq("deleted", false);
        if ( QueryUtils.hasText(keyword) ) {
            List<Integer> ownerIds = userService.list(new QueryWrapper<User>()
                            .select("id")
                            .eq("deleted", false)
                            .and(w -> w.like("username", keyword.trim()).or().like("display_name", keyword.trim())))
                    .stream().map(User::getId).toList();
            QueryUtils.search(certificateQueryWrapper, keyword, "owner", ownerIds, "uuid", "comment", "ca_uuid");
        }
        if ( filter == null ) {
            filter = CertFilter.NONE;
        }
        QueryUtils.validity(certificateQueryWrapper, filter.status());
        if ( QueryUtils.hasText(filter.algorithm()) ) {
            certificateQueryWrapper.eq("algorithm", filter.algorithm());
        }
        if ( Objects.equals(AccountTypeConstant.ADMIN.getAccountType(), user.getRole()) ) {
            // ADMIN: own certificates plus certificates issued by CAs bound to the admin
            List<String> boundCaUuids = caBindingService.list(new QueryWrapper<CaBinding>()
                            .select("ca_uuid")
                            .eq("uid", user.getId()))
                    .stream().map(CaBinding::getCaUuid).toList();
            if ( boundCaUuids.isEmpty() ) {
                certificateQueryWrapper.eq("owner", user.getId());
            } else {
                certificateQueryWrapper.and(wrapper -> wrapper
                        .eq("owner", user.getId())
                        .or()
                        .in("ca_uuid", boundCaUuids));
            }
        } else if ( !Objects.equals(AccountTypeConstant.SUPERADMIN.getAccountType(), user.getRole()) ) {
            certificateQueryWrapper.eq("owner", user.getId());
        }
        boolean asc = isAsc == null || isAsc;
        if ( orderBy != null ) {
            switch (orderBy) {
                case "uuid" -> certificateQueryWrapper.orderBy(true, asc, "uuid");
                case "comment" -> certificateQueryWrapper.orderBy(true, asc, "comment");
                case "owner" -> certificateQueryWrapper.orderBy(true, asc, QueryUtils.usernameOf(Certificate.class, "owner"));
                case "status", "notAfter" -> certificateQueryWrapper.orderBy(true, asc, "not_after");
                case "createdAt" -> certificateQueryWrapper.orderBy(true, asc, "created_at");
                default -> {
                }
            }
        }
        certificateQueryWrapper.orderByAsc("id");
        resultPage = this.page(certificatePage, certificateQueryWrapper);
        if ( resultPage.getSize() == 0 || resultPage.getRecords() == null || resultPage.getRecords().isEmpty() ) {
            return new PageDTO<>(resultPage.getTotal(), null);
        }
        Set<Integer> ownerIds = resultPage.getRecords().stream()
                .map(Certificate::getOwner).collect(Collectors.toSet());
        Map<Integer, String> userMap = userService.listByIds(ownerIds)
                .stream().collect(Collectors.toMap(User::getId, User::getUsername));
        Map<String, Revocation> revoked = revocationService.statuses(RevocationService.SSL, resultPage.getRecords()
                .stream().collect(Collectors.toMap(Certificate::getUuid, Certificate::getCert, (a, b) -> a)));
        return new PageDTO<>(resultPage.getTotal(),
                resultPage.getRecords().stream().map(certificate -> {
                    CertInfoDTO dto = new CertInfoDTO();
                    Revocation r = revoked.get(certificate.getUuid());
                    if ( r != null ) {
                        dto.setRevokedAt(r.getRevokedAt());
                        dto.setRevocationReason(r.getReason());
                    }
                    dto.setUuid(certificate.getUuid());
                    dto.setAlgorithm(certificate.getAlgorithm());
                    dto.setKeySize(certificate.getKeySize());
                    dto.setCaUuid(certificate.getCaUuid());
                    dto.setComment(certificate.getComment());
                    dto.setNotBefore(certificate.getNotBefore());
                    dto.setNotAfter(certificate.getNotAfter());
                    dto.setCreatedAt(certificate.getCreatedAt());
                    dto.setModifiedAt(certificate.getModifiedAt());
                    dto.setOwner(userMap.getOrDefault(certificate.getOwner(), "Unknown"));
                    return dto;
                }).toList());
    }

    @Override
    public String getCertificateCert(String uuid, String owner) {
        QueryWrapper<User> userQueryWrapper = new QueryWrapper<>();
        userQueryWrapper.eq("username", owner)
                        .eq("deleted", false);
        User user = userService.getOne(userQueryWrapper);
        if ( user == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The user does not exist.");
        }
        QueryWrapper<Certificate> certificateQueryWrapper = new QueryWrapper<>();
        certificateQueryWrapper.eq("uuid", uuid)
                            .eq("deleted", false);
        Certificate certificate = this.getOne(certificateQueryWrapper);
        if ( certificate == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The certificate does not exist.");
        }
        if (
                Objects.equals(certificate.getOwner(), user.getId()) ||
                (
                        user.getRole() == AccountTypeConstant.ADMIN.getAccountType() &&
                        caBindingService.exists(new QueryWrapper<CaBinding>()
                                .eq("ca_uuid", certificate.getCaUuid())
                                .eq("uid", user.getId()))
                ) ||
                user.getRole() == AccountTypeConstant.SUPERADMIN.getAccountType()
        ) {
            return certificate.getCert();
        }
        throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(), "The certificate is not yours.");
    }

    @Override
    public String getCertificateCertChain(String uuid, String owner, Boolean needRootCa) {
        QueryWrapper<User> userQueryWrapper = new QueryWrapper<>();
        userQueryWrapper.eq("username", owner)
                .eq("deleted", false);
        User user = userService.getOne(userQueryWrapper);
        if ( user == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The user does not exist.");
        }
        QueryWrapper<Certificate> certificateQueryWrapper = new QueryWrapper<>();
        certificateQueryWrapper.eq("uuid", uuid)
                .eq("deleted", false);
        Certificate certificate = this.getOne(certificateQueryWrapper);
        if ( certificate == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The certificate does not exist.");
        }
        if ( !Objects.equals( certificate.getOwner(), user.getId() ) &&
             !( user.getRole() == AccountTypeConstant.ADMIN.getAccountType() &&
                     caBindingService.exists( new QueryWrapper<CaBinding>()
                             .eq("ca_uuid", certificate.getCaUuid())
                             .eq("uid", user.getId())) ) &&
             user.getRole() != AccountTypeConstant.SUPERADMIN.getAccountType()
        ) {
            throw new ParamValidateException(
                    ResultStatusCodeConstant.FORBIDDEN.getResultCode(), "The certificate is not yours."
            );
        }
        // 收集证书链（处理二次编码）
        List<String> certChain = new ArrayList<>();
        // 处理当前证书
        String certBase64 = certificate.getCert();
        if (certBase64 != null && !certBase64.isEmpty()) {
            try {
                // 解码二次编码的PEM字符串（原始PEM内容）
                String pemContent = new String(
                        Base64.getDecoder().decode(certBase64),
                        StandardCharsets.UTF_8
                );
                certChain.add(pemContent);
            } catch (IllegalArgumentException e) {
                throw new ParamValidateException(
                        ResultStatusCodeConstant.FAILED.getResultCode(),
                        "Invalid certificate format in database."
                );
            }
        }
        // 向上查找CA链
        String currentCaUuid = certificate.getCaUuid();
        while (currentCaUuid != null && !currentCaUuid.isEmpty()) {
            Ca ca = caService.getOne(new QueryWrapper<Ca>()
                    .eq("uuid", currentCaUuid)
                    .eq("deleted", false));
            if (ca == null) {
                break;
            }
            String caCertBase64 = ca.getCert();
            if (caCertBase64 != null && !caCertBase64.isEmpty()) {
                try {
                    String pemContent = new String(
                            Base64.getDecoder().decode(caCertBase64),
                            StandardCharsets.UTF_8
                    );
                    certChain.add(pemContent);
                } catch (IllegalArgumentException e) {
                    throw new ParamValidateException(
                            ResultStatusCodeConstant.FAILED.getResultCode(),
                            "Invalid CA certificate format in database."
                    );
                }
            }
            currentCaUuid = ca.getParentCa();
        }
        // 根据needRootCa参数决定是否移除根CA
        if (!needRootCa && !certChain.isEmpty()) {
            // 根CA是最后一个添加的证书，移除它
            certChain.remove(certChain.size() - 1);
        }
        // 拼接证书链并Base64编码
        String chainContent = String.join("\n", certChain);
        return Base64.getEncoder().encodeToString(
                chainContent.getBytes(StandardCharsets.UTF_8)
        );
    }

    @Override
    public String getCertificatePrivkey(String uuid, String confirmPassword, String owner) throws Exception {
        QueryWrapper<User> userQueryWrapper = new QueryWrapper<>();
        userQueryWrapper.eq("username", owner)
                        .eq("deleted", false);
        User user = userService.getOne(userQueryWrapper);
        if ( user == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The user does not exist.");
        }
        if ( !AuthUtils.matchesPassword(confirmPassword, user.getPassword()) ) {
            throw new LoginException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(), "Password validation failed.");
        }
        return privkeyOf(uuid, user);
    }

    @Override
    public String getCertificatePrivkeyOf(String uuid, String owner) throws Exception {
        QueryWrapper<User> userQueryWrapper = new QueryWrapper<>();
        userQueryWrapper.eq("username", owner)
                        .eq("deleted", false);
        User user = userService.getOne(userQueryWrapper);
        if ( user == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The user does not exist.");
        }
        return privkeyOf(uuid, user);
    }

    private String privkeyOf(String uuid, User user) throws Exception {
        QueryWrapper<Certificate> certificateQueryWrapper = new QueryWrapper<>();
        certificateQueryWrapper.eq("uuid", uuid)
                            .eq("deleted", false);
        Certificate certificate = this.getOne(certificateQueryWrapper);
        if ( certificate == null) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The certificate does not exist.");
        }
        if (
                Objects.equals(certificate.getOwner(), user.getId()) ||
                (
                        user.getRole() == AccountTypeConstant.ADMIN.getAccountType() &&
                        caBindingService.exists(new QueryWrapper<CaBinding>()
                                .eq("ca_uuid", certificate.getCaUuid())
                                .eq("uid", user.getId()))
                ) ||
                user.getRole() == AccountTypeConstant.SUPERADMIN.getAccountType()
        ) {
            return EncryptAndDecryptUtils.decrypt(certificate.getPrivkey());
        }
        throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(), "The certificate is not yours.");
    }

    @Override
    public Boolean updateCertComment(String uuid, String comment, String owner) {
        QueryWrapper<User> userQueryWrapper = new QueryWrapper<>();
        userQueryWrapper.eq("username", owner)
                        .eq("deleted", false);
        User user = userService.getOne(userQueryWrapper);
        if ( user == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The user does not exist.");
        }
        QueryWrapper<Certificate> certificateQueryWrapper = new QueryWrapper<>();
        certificateQueryWrapper.eq("uuid",uuid)
                            .eq("deleted", false);
        Certificate certificate = this.getOne(certificateQueryWrapper);
        if ( certificate == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The certificate does not exist.");
        }
        if (
                Objects.equals(certificate.getOwner(), user.getId()) ||
                (
                        user.getRole() == AccountTypeConstant.ADMIN.getAccountType() &&
                        caBindingService.exists(new QueryWrapper<CaBinding>()
                                .eq("ca_uuid", certificate.getCaUuid())
                                .eq("uid", user.getId()))
                ) ||
                user.getRole() == AccountTypeConstant.SUPERADMIN.getAccountType()
        ) {
            certificate.setComment(comment);
            certificate.setModifiedAt(LocalDateTime.now());
            return this.updateById(certificate);
        }
        throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(), "The certificate is not yours.");
    }

    @Override
    public ResponseCertDTO requestCert(RequestCertDTO requestCertDTO, String owner) throws Exception {
        QueryWrapper<User> userQueryWrapper = new QueryWrapper<>();
        userQueryWrapper.eq("username", owner)
                        .eq("deleted", false);
        User user = userService.getOne(userQueryWrapper);
        if ( user == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The user does not exist.");
        }
        QueryWrapper<Ca> caQueryWrapper = new QueryWrapper<>();
        caQueryWrapper.eq("uuid", requestCertDTO.getCaUuid())
                    .eq("available", true)
                    .eq("deleted", false);
        Ca ca = caService.getOne(caQueryWrapper);
        if ( ca == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The CA does not exist.");
        }
        QueryWrapper<CaBinding> caBindingQueryWrapper = new QueryWrapper<>();
        caBindingQueryWrapper.eq("uid", user.getId())
                .eq("ca_uuid", requestCertDTO.getCaUuid());
        if (
                ( caBindingService.getOne(caBindingQueryWrapper) != null && ca.getAvailable() ) ||
                Objects.equals( ca.getOwner(), user.getId() ) ||
                user.getRole() == AccountTypeConstant.SUPERADMIN.getAccountType()
        ) {
            GenResponse genResponse = SslCertGenerator.generateSslCertificate(
                    new CertGenRequest(requestCertDTO, EncryptAndDecryptUtils.decrypt(ca.getPrivkey()), ca.getCert(), user.getEmail())
                            .setExtensions(pkiExtensions.options())
                            .setCaUuid(ca.getUuid()));
            LocalDateTime now = LocalDateTime.now();
            Certificate certificate = genResponse.toCert(ca.getUuid(), user.getId(), now, now);
            if ( this.save(certificate) ) {
                revocationService.recordSerial(RevocationService.SSL, certificate.getUuid(), certificate.getCert());
                return new ResponseCertDTO(genResponse, ca.getUuid());
            }
            return null;
        }
        throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(), "The CA is not yours.");
    }

    @Override
    public ResponseCertDTO renewCert(String oldCertUuid, Integer expiry, String owner) throws Exception {
        return renewCert(oldCertUuid, expiry, owner, false);
    }

    @Override
    public ResponseCertDTO renewCert(String oldCertUuid, Integer expiry, String owner, Boolean revokeOld) throws Exception {
        QueryWrapper<User> userQueryWrapper = new QueryWrapper<>();
        userQueryWrapper.eq("username", owner)
                        .eq("deleted", false);
        User user = userService.getOne(userQueryWrapper);
        if ( user == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The user does not exist.");
        }
        QueryWrapper<Certificate> certificateQueryWrapper = new QueryWrapper<>();
        certificateQueryWrapper.eq("uuid", oldCertUuid)
                            .eq("deleted", false);
        Certificate certificate = this.getOne(certificateQueryWrapper);
        if ( certificate == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The certificate does not exist.");
        }
        if (
                Objects.equals(certificate.getOwner(), user.getId()) ||
                (
                        user.getRole() == AccountTypeConstant.ADMIN.getAccountType() &&
                        caBindingService.exists(new QueryWrapper<CaBinding>()
                                .eq("ca_uuid", certificate.getCaUuid())
                                .eq("uid", user.getId()))
                ) ||
                user.getRole() == AccountTypeConstant.SUPERADMIN.getAccountType()
        ) {
            QueryWrapper<Ca> caQueryWrapper = new QueryWrapper<>();
            caQueryWrapper.eq("uuid", certificate.getCaUuid())
                        .eq("available", true)
                        .eq("deleted", false);
            Ca ca = caService.getOne(caQueryWrapper);
            if ( ca == null ) {
                throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The CA does not exist.");
            }
            QueryWrapper<CaBinding> caBindingQueryWrapper = new QueryWrapper<>();
            caBindingQueryWrapper.eq("uid", user.getId())
                    .eq("ca_uuid", ca.getUuid());
            if (
                    ( caBindingService.getOne(caBindingQueryWrapper) != null && ca.getAvailable() ) ||
                    Objects.equals( ca.getOwner(), user.getId() ) ||
                    user.getRole() == AccountTypeConstant.SUPERADMIN.getAccountType()
            ) {
                String oldCertPem = certificate.getCert();
                GenResponse genResponse = SslCertGenerator.renewSslCertificate(new CertRenewRequest()
                        .setCaKey(EncryptAndDecryptUtils.decrypt(ca.getPrivkey()))
                        .setCa(ca.getCert())
                        .setUuid(oldCertUuid)
                        .setOldPrivkey(EncryptAndDecryptUtils.decrypt(certificate.getPrivkey()))
                        .setOldCert(certificate.getCert())
                        .setNewExpiry(expiry)
                        .setComment(certificate.getComment())
                        .setExtensions(pkiExtensions.options())
                        .setCaUuid(ca.getUuid()));
                certificate.setCert(genResponse.getCert());
                certificate.setNotBefore(genResponse.getNotBefore());
                certificate.setNotAfter(genResponse.getNotAfter());
                certificate.setModifiedAt(LocalDateTime.now());
                UpdateWrapper<Certificate> certificateUpdateWrapper = new UpdateWrapper<>();
                certificateUpdateWrapper.eq("uuid", oldCertUuid);
                String previousSerial = serialOf(oldCertPem);
                // Keep the replaced version revocable even if it predates the serial table
                revocationService.recordSerial(RevocationService.SSL, oldCertUuid, oldCertPem);
                boolean result = this.update(certificate, certificateUpdateWrapper);
                if (result) {
                    revocationService.recordSerial(RevocationService.SSL, oldCertUuid, certificate.getCert());
                    if ( Boolean.TRUE.equals(revokeOld) && previousSerial != null ) {
                        revocationService.revokeSerial(RevocationService.SSL, oldCertUuid, previousSerial,
                                RevocationService.SUPERSEDED, user.getId());
                    }
                    genResponse.setPrivkey(null);
                    return new ResponseCertDTO(genResponse, ca.getUuid());
                }
                return null;
            }
            throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(), "The CA is not yours.");
        }
        throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(), "The certificate is not yours.");
    }

    @Override
    public Boolean deleteCert(String uuid, String owner) {
        return deleteCert(uuid, owner, null);
    }

    @Override
    public Boolean deleteCert(String uuid, String owner, Integer revokeReason) {
        User user = activeUser(owner);
        Certificate certificate = manageable(uuid, user);
        if ( revokeReason != null && certificate.getNotAfter().isAfter(LocalDateTime.now())
                && revocationService.status(RevocationService.SSL, uuid) == null ) {
            revocationService.revoke(RevocationService.SSL, uuid, revokeReason, null, user.getId(), false);
        }
        certificate.setModifiedAt(LocalDateTime.now());
        certificate.setDeleted(true);
        return this.updateById(certificate);
    }

    @Override
    public List<String> revokeCert(String uuid, String owner, int reason, LocalDateTime invalidityDate,
                                   boolean allVersions) {
        User user = activeUser(owner);
        manageable(uuid, user);
        if ( reason == RevocationService.PRIVILEGE_WITHDRAWN
                && user.getRole() == AccountTypeConstant.USER.getAccountType() ) {
            throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(),
                    "Only administrators can revoke with reason privilegeWithdrawn.");
        }
        return revocationService.revoke(RevocationService.SSL, uuid, reason, invalidityDate, user.getId(), allVersions);
    }

    private User activeUser(String username) {
        User user = userService.getOne(new QueryWrapper<User>().eq("username", username).eq("deleted", false));
        if ( user == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The user does not exist.");
        }
        return user;
    }

    /**
     * A certificate the user may delete or revoke: their own, issued by a CA bound to them (admins), or any
     * (superadmins)
     */
    private Certificate manageable(String uuid, User user) {
        Certificate certificate = this.getOne(new QueryWrapper<Certificate>().eq("uuid", uuid).eq("deleted", false));
        if ( certificate == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The certificate does not exist.");
        }
        if (
                Objects.equals( certificate.getOwner(), user.getId() ) ||
                (
                        user.getRole() == AccountTypeConstant.ADMIN.getAccountType() &&
                        caBindingService.exists(new QueryWrapper<CaBinding>()
                                .eq("ca_uuid", certificate.getCaUuid())
                                .eq("uid", user.getId()))
                ) ||
                user.getRole() == AccountTypeConstant.SUPERADMIN.getAccountType()
        ) {
            return certificate;
        }
        throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(), "The certificate is not yours.");
    }

    @Override
    public Long countCertificates(String owner) {
        QueryWrapper<User> userQueryWrapper = new QueryWrapper<>();
        userQueryWrapper.eq("username", owner)
                .eq("deleted", false);
        User user = userService.getOne(userQueryWrapper);
        if ( user == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The user does not exist.");
        }
        return this.count(new QueryWrapper<Certificate>().eq("owner", user.getId()).eq("deleted", false));
    }

    @Override
    public Long countAllCertificates() {
        return this.count(new QueryWrapper<Certificate>().eq("deleted", false));
    }

    @Override
    public Long countCaSigned(String owner, String uuid, Boolean caOrSsl) {
        QueryWrapper<User> userQueryWrapper = new QueryWrapper<>();
        userQueryWrapper.eq("username", owner)
                .eq("deleted", false);
        User user = userService.getOne(userQueryWrapper);
        if ( user == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The user does not exist.");
        }
        QueryWrapper<Ca> caQueryWrapper = new QueryWrapper<>();
        caQueryWrapper.eq("uuid", uuid)
                .eq("deleted", false);
        Ca ca = caService.getOne(caQueryWrapper);
        if ( ca == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The CA does not exist.");
        }
        if (
                Objects.equals( ca.getOwner(), user.getId() ) ||
                        user.getRole() == AccountTypeConstant.SUPERADMIN.getAccountType()
        ) {
            if ( caOrSsl ) {
                return caService.count(new QueryWrapper<Ca>().eq("parent_ca", uuid).eq("deleted", false));
            } else {
                return this.count(new QueryWrapper<Certificate>().eq("ca_uuid", uuid).eq("deleted", false));
            }
        }
        throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(), "The CA is not yours.");
    }

    private static String serialOf(String certBase64) {
        try {
            return com.gregperlinli.certvault.certificate.CrlBuilder.hex(
                    com.gregperlinli.certvault.utils.CertUtils.parseCertificate(certBase64).getSerialNumber());
        } catch ( Exception e ) {
            return null;
        }
    }
}
