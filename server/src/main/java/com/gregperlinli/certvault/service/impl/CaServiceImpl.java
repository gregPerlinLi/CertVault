package com.gregperlinli.certvault.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.gregperlinli.certvault.certificate.CaGenerator;
import com.gregperlinli.certvault.certificate.CertAnalyzer;
import com.gregperlinli.certvault.certificate.PlatformCaLookup;
import com.gregperlinli.certvault.constant.AccountTypeConstant;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.dto.*;
import com.gregperlinli.certvault.domain.entities.*;
import com.gregperlinli.certvault.domain.exception.LoginException;
import com.gregperlinli.certvault.domain.exception.ParamValidateException;
import com.gregperlinli.certvault.mapper.CaMapper;
import com.gregperlinli.certvault.service.interfaces.ICaBindingService;
import com.gregperlinli.certvault.service.RevocationService;
import com.gregperlinli.certvault.service.interfaces.ICaService;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.gregperlinli.certvault.service.interfaces.IUserService;
import com.gregperlinli.certvault.utils.AuthUtils;
import com.gregperlinli.certvault.utils.CertUtils;
import com.gregperlinli.certvault.utils.EncryptAndDecryptUtils;
import com.gregperlinli.certvault.utils.QueryUtils;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.bouncycastle.cert.X509CertificateHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * <p>
 * CA列表 服务实现类
 * </p>
 *
 * @author gregPerlinLi
 * @since 2025-03-03
 */
@Slf4j
@Service
public class CaServiceImpl extends ServiceImpl<CaMapper, Ca> implements ICaService {

    @Resource
    @org.springframework.context.annotation.Lazy
    RevocationService revocationService;

    @Resource
    com.gregperlinli.certvault.certificate.PkiExtensions pkiExtensions;

    @Resource
    IUserService userService;

    @Resource
    ICaBindingService caBindingService;

    @Override
    public PageDTO<CaInfoDTO> getCas(String keyword, CertFilter filter, String owner, Integer page, Integer limit, Boolean isAsc, String orderBy) {
        User user = userService.getOne(new QueryWrapper<User>().eq("username", owner).eq("deleted", false));
        if ( user == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The user does not exist.");
        }
        QueryWrapper<Ca> caQueryWrapper = new QueryWrapper<>();
        caQueryWrapper.eq("deleted", false);
        if ( !Objects.equals( AccountTypeConstant.SUPERADMIN.getAccountType(), user.getRole() ) ) {
            caQueryWrapper.eq("owner", user.getId());
        }
        return queryCas(caQueryWrapper, keyword, filter, page, limit, isAsc, orderBy);
    }

    @Override
    public PageDTO<CaInfoDTO> getBoundCas(String keyword, CertFilter filter, String username, Integer page, Integer limit, Boolean isAsc, String orderBy) {
        User user = userService.getOne(new QueryWrapper<User>().eq("username", username).eq("deleted", false));
        if ( user == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The user does not exist.");
        }
        List<CaBinding> caBindings = caBindingService.list(new QueryWrapper<CaBinding>().eq("uid", user.getId()));
        if ( caBindings.isEmpty() ) {
            return new PageDTO<>(0L, null);
        }
        QueryWrapper<Ca> caQueryWrapper = new QueryWrapper<>();
        caQueryWrapper.in("uuid", caBindings.stream().map(CaBinding::getCaUuid).toList())
                .eq("available", true)
                .eq("deleted", false);
        return queryCas(caQueryWrapper, keyword, filter, page, limit, isAsc, orderBy);
    }

    /**
     * Apply search, filters and sorting to a scoped CA query and page it
     */
    private PageDTO<CaInfoDTO> queryCas(QueryWrapper<Ca> caQueryWrapper, String keyword, CertFilter filter,
                                        Integer page, Integer limit, Boolean isAsc, String orderBy) {
        if ( QueryUtils.hasText(keyword) ) {
            List<Integer> ownerIds = userService.list(new QueryWrapper<User>()
                            .select("id")
                            .eq("deleted", false)
                            .and(w -> w.like("username", keyword.trim()).or().like("display_name", keyword.trim())))
                    .stream().map(User::getId).toList();
            QueryUtils.search(caQueryWrapper, keyword, "owner", ownerIds, "uuid", "comment");
        }
        if ( filter == null ) {
            filter = CertFilter.NONE;
        }
        QueryUtils.validity(caQueryWrapper, filter.status());
        if ( QueryUtils.hasText(filter.algorithm()) ) {
            caQueryWrapper.eq("algorithm", filter.algorithm());
        }
        if ( "root".equals(filter.type()) ) {
            caQueryWrapper.isNull("parent_ca");
        } else if ( "intermediate".equals(filter.type()) ) {
            caQueryWrapper.isNotNull("parent_ca");
        }
        if ( filter.available() != null ) {
            caQueryWrapper.eq("available", filter.available());
        }
        boolean asc = isAsc == null || isAsc;
        if ( orderBy != null ) {
            switch (orderBy) {
                case "uuid" -> caQueryWrapper.orderBy(true, asc, "uuid");
                case "comment" -> caQueryWrapper.orderBy(true, asc, "comment");
                case "owner" -> caQueryWrapper.orderBy(true, asc, QueryUtils.usernameOf(Ca.class, "owner"));
                case "status" -> caQueryWrapper.orderBy(true, asc, "available", "not_after");
                case "notAfter" -> caQueryWrapper.orderBy(true, asc, "not_after");
                case "createdAt" -> caQueryWrapper.orderBy(true, asc, "created_at");
                default -> {
                }
            }
        }
        caQueryWrapper.orderByAsc("id");
        Page<Ca> resultPage = this.page(new Page<>(page, limit), caQueryWrapper);
        if ( resultPage.getRecords() == null || resultPage.getRecords().isEmpty() ) {
            return new PageDTO<>(resultPage.getTotal(), null);
        }
        Set<Integer> ownerIds = resultPage.getRecords().stream()
                .map(Ca::getOwner).collect(Collectors.toSet());
        Map<Integer, String> userMap = userService.listByIds(ownerIds)
                .stream().collect(Collectors.toMap(User::getId, User::getUsername));
        Map<String, Revocation> revoked = revocationService.statuses(RevocationService.CA, resultPage.getRecords()
                .stream().collect(Collectors.toMap(Ca::getUuid, Ca::getCert, (a, b) -> a)));
        return new PageDTO<>(resultPage.getTotal(),
                resultPage.getRecords().stream().map(ca -> {
                    CaInfoDTO dto = new CaInfoDTO();
                    Revocation r = revoked.get(ca.getUuid());
                    if ( r != null ) {
                        dto.setRevokedAt(r.getRevokedAt());
                        dto.setRevocationReason(r.getReason());
                    }
                    dto.setUuid(ca.getUuid());
                    dto.setAlgorithm(ca.getAlgorithm());
                    dto.setKeySize(ca.getKeySize());
                    dto.setParentCa(ca.getParentCa());
                    dto.setAllowSubCa(ca.getAllowSubCa());
                    dto.setExternalIssuer(issuedElsewhere(ca));
                    dto.setComment(ca.getComment());
                    dto.setAvailable(ca.getAvailable());
                    dto.setNotBefore(ca.getNotBefore());
                    dto.setNotAfter(ca.getNotAfter());
                    dto.setCreatedAt(ca.getCreatedAt());
                    dto.setModifiedAt(ca.getModifiedAt());
                    dto.setOwner(userMap.getOrDefault(ca.getOwner(), "Unknown"));
                    return dto;
                }).toList());
    }

    @Override
    public PageDTO<UserProfileDTO> getBoundUsers(String keyword, Integer role, String uuid, String owner, Integer page, Integer limit, Boolean isAsc, String orderBy) {
        Page<User> userPage = new Page<>(page, limit);
        Page<User> resultPage;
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
        Ca ca = this.getOne(caQueryWrapper);
        if ( ca == null) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The CA does not exist.");
        }
        if (
                !Objects.equals( ca.getOwner(), user.getId() ) &&
                !(user.getRole() == AccountTypeConstant.SUPERADMIN.getAccountType())
        ) {
            throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(), "The CA is not yours.");
        }
        QueryWrapper<CaBinding> caBindingQueryWrapper = new QueryWrapper<>();
        caBindingQueryWrapper.eq("ca_uuid", uuid);
        List<CaBinding> caBindings = caBindingService.list(caBindingQueryWrapper);
        if ( caBindings.isEmpty() ) {
            return new PageDTO<>(0L, null);
        }
        userQueryWrapper.clear();
        userQueryWrapper.in("id", caBindings.stream().map(CaBinding::getUid).toList());
        QueryUtils.users(userQueryWrapper, keyword, role, isAsc, orderBy);
        resultPage = userService.page(userPage, userQueryWrapper);
        if ( resultPage.getSize() == 0 || resultPage.getRecords() == null || resultPage.getRecords().isEmpty() ) {
            return new PageDTO<>(resultPage.getTotal(), null);
        }
        return new PageDTO<>(resultPage.getTotal(),
                resultPage.getRecords().stream().map(UserProfileDTO::new).toList());
    }

    @Override
    public PageDTO<UserProfileDTO> getNotBoundUsers(String keyword, Integer role, String uuid, String owner, Integer page, Integer limit, Boolean isAsc, String orderBy) {
        Page<User> userPage = new Page<>(page, limit);
        Page<User> resultPage;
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
        Ca ca = this.getOne(caQueryWrapper);
        if ( ca == null) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The CA does not exist.");
        }
        if (
                !Objects.equals( ca.getOwner(), user.getId() ) &&
                        !(user.getRole() == AccountTypeConstant.SUPERADMIN.getAccountType())
        ) {
            throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(), "The CA is not yours.");
        }
        QueryWrapper<CaBinding> caBindingQueryWrapper = new QueryWrapper<>();
        caBindingQueryWrapper.eq("ca_uuid", uuid);
        List<CaBinding> caBindings = caBindingService.list(caBindingQueryWrapper);
        Set<Integer> uids = caBindings.stream().map(CaBinding::getUid).collect(Collectors.toSet());
        userQueryWrapper.clear();
        if ( !uids.isEmpty() ) {
            userQueryWrapper.notIn("id", uids);
        }
        QueryUtils.users(userQueryWrapper, keyword, role, isAsc, orderBy);
        resultPage = userService.page(userPage, userQueryWrapper);
        if ( resultPage.getSize() == 0 || resultPage.getRecords() == null || resultPage.getRecords().isEmpty() ) {
            return new PageDTO<>(resultPage.getTotal(), null);
        }
        return new PageDTO<>(resultPage.getTotal(),
                resultPage.getRecords().stream().map(UserProfileDTO::new).toList());
    }

    @Override
    public String getCaCert(String uuid, String owner) {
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
        Ca ca = this.getOne(caQueryWrapper);
        if ( ca == null) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The CA does not exist.");
        }
        QueryWrapper<CaBinding> caBindingQueryWrapper = new QueryWrapper<>();
        caBindingQueryWrapper.eq("uid", user.getId())
                            .eq("ca_uuid", uuid);
        if (
                ( caBindingService.getOne(caBindingQueryWrapper) != null && ca.getAvailable() ) ||
                Objects.equals( ca.getOwner(), user.getId() ) ||
                user.getRole() == AccountTypeConstant.SUPERADMIN.getAccountType()
        ) {
            return ca.getCert();
        }
        throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(), "The CA is not yours.");
    }

    @Override
    public String getCaCertChain(String uuid, String owner, Boolean needRootCa) {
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
        Ca currentCa = this.getOne(caQueryWrapper);
        if ( currentCa == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The certificate does not exist.");
        }
        boolean boundAndAvailable = currentCa.getAvailable() && caBindingService.exists( new QueryWrapper<CaBinding>()
                .eq("ca_uuid", currentCa.getUuid())
                .eq("uid", user.getId()) );
        if ( !Objects.equals( currentCa.getOwner(), user.getId() ) &&
                !boundAndAvailable &&
                !Objects.equals( user.getRole(), AccountTypeConstant.SUPERADMIN.getAccountType() )
        ) {
            throw new ParamValidateException(
                    ResultStatusCodeConstant.FORBIDDEN.getResultCode(), "The certificate is not yours."
            );
        }
        // 收集证书链（处理二次编码）
        List<String> certChain = new ArrayList<>();
        // 处理当前证书
        String certBase64 = currentCa.getCert();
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
        String currentCaUuid = currentCa.getParentCa();
        while (currentCaUuid != null && !currentCaUuid.isEmpty()) {
            Ca ca = this.getOne(new QueryWrapper<Ca>()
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
    public String getCaPrivKey(String uuid, String confirmPassword, String owner) throws Exception {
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
        QueryWrapper<Ca> caQueryWrapper = new QueryWrapper<>();
        caQueryWrapper.eq("uuid", uuid)
                    .eq("deleted", false);
        Ca ca = this.getOne(caQueryWrapper);
        if ( ca == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The CA does not exist.");
        }
        if (
                Objects.equals( ca.getOwner(), user.getId() ) ||
                user.getRole() == AccountTypeConstant.SUPERADMIN.getAccountType()
        ) {
            return EncryptAndDecryptUtils.decrypt(ca.getPrivkey());
        }
        throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(), "The CA is not yours.");
    }

    @Override
    public Boolean updateCaComment(String uuid, String owner, String comment) {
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
        Ca ca = this.getOne(caQueryWrapper);
        if ( ca == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The CA does not exist.");
        }
        if (
                Objects.equals( ca.getOwner(), user.getId() ) ||
                user.getRole() == AccountTypeConstant.SUPERADMIN.getAccountType()
        ) {
            ca.setComment(comment);
            ca.setModifiedAt(LocalDateTime.now());
            return this.updateById(ca);
        }
        throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(), "The CA is not yours.");
    }

    @Override
    public Boolean modifyCaAvailability(String uuid, String owner) {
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
        Ca ca = this.getOne(caQueryWrapper);
        if ( ca == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The CA does not exist.");
        }
        if (
                Objects.equals( ca.getOwner(), user.getId() ) ||
                user.getRole() == AccountTypeConstant.SUPERADMIN.getAccountType()
        ) {
            UpdateWrapper<Ca> caUpdateWrapper = new UpdateWrapper<>();
            caUpdateWrapper.eq("uuid", uuid)
                        .set("available", !ca.getAvailable());
            boolean result = this.update(caUpdateWrapper);
            if ( result ) {
                return !ca.getAvailable();
            }
            throw new ParamValidateException(ResultStatusCodeConstant.FAILED.getResultCode(), "Update failed.");
        }
        throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(), "The CA is not yours.");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ResponseCaDTO importCa(ImportCertDTO importCertDTO, String owner) throws Exception {
        QueryWrapper<User> userQueryWrapper = new QueryWrapper<>();
        userQueryWrapper.eq("username", owner)
                .eq("deleted", false);
        User user = userService.getOne(userQueryWrapper);
        if ( user == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The user does not exist.");
        }
        if ( !CertAnalyzer.certVerify(importCertDTO.getPrivkey(), importCertDTO.getCertificate()) ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), "The certificate is invalid.");
        }
        if ( !CertAnalyzer.verifyIsCa(importCertDTO.getCertificate()) ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), "The certificate is not a CA.");
        }
        String privateKeyAlgorithm = CertUtils.getPrivateKeyAlgorithm(CertUtils.parsePrivateKey(importCertDTO.getPrivkey()));
        String certificatePublicKeyAlgorithm = CertUtils.getCertificatePublicKeyAlgorithm(CertUtils.parseCertificate(importCertDTO.getCertificate()));
        String algorithm = null;
        if ( Objects.equals( privateKeyAlgorithm, certificatePublicKeyAlgorithm ) ) {
            algorithm = certificatePublicKeyAlgorithm;
        } else if ( "ECDSA".equals( privateKeyAlgorithm ) && "EC".equals( certificatePublicKeyAlgorithm )) {
            algorithm = certificatePublicKeyAlgorithm;
        } else if ( "EdDSA".equals( privateKeyAlgorithm ) && "Ed25519".equals( certificatePublicKeyAlgorithm) ) {
            algorithm = certificatePublicKeyAlgorithm;
        } else {
            throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), "The algorithm of private key and certificate are not compatible.");
        }
        Integer privateKeySize = CertUtils.getPrivateKeySize(CertUtils.parsePrivateKey(importCertDTO.getPrivkey()));
        Integer certificatePublicKeySize = CertUtils.getCertificatePublicKeySize(CertUtils.parseCertificate(importCertDTO.getCertificate()));
        Integer keySize = null;
        if ( Objects.equals( privateKeySize, certificatePublicKeySize ) ) {
            keySize = privateKeySize;
        } else {
            throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), "The key size of private key and certificate are not compatible.");
        }
        CertificateDetails certificateDetails = CertAnalyzer.analyzeCertificate(importCertDTO.getCertificate());
        LocalDateTime now = LocalDateTime.now();
        Ca ca = new Ca();
        ca.setUuid(UUID.randomUUID().toString());
        ca.setAlgorithm(algorithm);
        ca.setKeySize(keySize);
        ca.setPrivkey(EncryptAndDecryptUtils.encrypt(importCertDTO.getPrivkey()));
        ca.setCert(importCertDTO.getCertificate());
        Integer pathLen = CertUtils.getPathLen(CertUtils.parseCertificate(importCertDTO.getCertificate()));
        ca.setAllowSubCa(pathLen == null || pathLen > 0);
        ca.setOwner(user.getId());
        ca.setComment(importCertDTO.getComment());
        ca.setAvailable(true);
        ca.setNotBefore(certificateDetails.getNotBefore());
        ca.setNotAfter(certificateDetails.getNotAfter());
        ca.setCreatedAt(now);
        ca.setModifiedAt(now);
        ca.setDeleted(false);
        if ( this.save(ca) ) {
            revocationService.recordSerial(RevocationService.CA, ca.getUuid(), ca.getCert());
            CaBinding caBinding = new CaBinding();
            caBinding.setUid(user.getId());
            caBinding.setCaUuid(ca.getUuid());
            caBinding.setCreatedAt(now);
            caBindingService.save(caBinding);
            ca.setPrivkey(null);
            return new ResponseCaDTO(ca);
        }
        return null;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ResponseCaDTO requestCa(RequestCertDTO requestCertDTO, String owner) throws Exception {
        QueryWrapper<User> userQueryWrapper = new QueryWrapper<>();
        userQueryWrapper.eq("username", owner)
                        .eq("deleted", false);
        User user = userService.getOne(userQueryWrapper);
        if ( user == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The user does not exist.");
        }
        LocalDateTime now = LocalDateTime.now();
        boolean result = false;
        GenResponse genResponse = null;
        if ( requestCertDTO.getCaUuid() == null || requestCertDTO.getCaUuid().isEmpty() ) {
            checkCaKey(requestCertDTO.getAlgorithm(), requestCertDTO.getKeySize());
            genResponse = CaGenerator.generateCaCertificate(new CaGenRequest(requestCertDTO, user.getEmail())
                    .setExtensions(pkiExtensions.options()));
            result = this.save(genResponse.toCa(user.getId(), now, now));
        } else {
            QueryWrapper<Ca> caQueryWrapper = new QueryWrapper<>();
            caQueryWrapper.eq("uuid", requestCertDTO.getCaUuid())
                    .eq("available", true)
                    .eq("deleted", false);
            Ca ca = this.getOne(caQueryWrapper);
            if ( ca == null ) {
                throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The CA does not exist.");
            }
            if ( !ca.getAllowSubCa() ) {
                throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(), "The CA does not allow sub CA.");
            }
            int levels = subCaLevels(ca);
            if ( levels == 0 ) {
                throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(), "The CA does not allow sub CA.");
            }
            if ( levels == 1 && Boolean.TRUE.equals(requestCertDTO.getAllowSubCa()) ) {
                throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(),
                        "The CA only allows sub CAs that cannot issue further CAs.");
            }
            checkCaKey(ca.getAlgorithm(), requestCertDTO.getKeySize());
            QueryWrapper<CaBinding> caBindingQueryWrapper = new QueryWrapper<>();
            caBindingQueryWrapper.eq("uid", user.getId())
                    .eq("ca_uuid", requestCertDTO.getCaUuid());
            if (
                    ( caBindingService.getOne(caBindingQueryWrapper) != null && ca.getAvailable() ) ||
                    Objects.equals( ca.getOwner(), user.getId() ) ||
                    user.getRole() == AccountTypeConstant.SUPERADMIN.getAccountType()
            ) {
                genResponse = CaGenerator.generateCaCertificate(new CaGenRequest(requestCertDTO, EncryptAndDecryptUtils.decrypt(ca.getPrivkey()), ca.getCert(), requestCertDTO.getAllowSubCa(), user.getEmail())
                        .setExtensions(pkiExtensions.options())
                        .setParentCaUuid(ca.getUuid()));
                result = this.save(genResponse.toIntCa(ca.getUuid(), requestCertDTO.getAllowSubCa(), user.getId(), now, now));
            } else {
                throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(), "The CA is not yours.");
            }
        }
        if ( result ) {
            revocationService.recordSerial(RevocationService.CA, genResponse.getUuid(), genResponse.getCert());
            CaBinding caBinding = new CaBinding();
            caBinding.setCaUuid(genResponse.getUuid());
            caBinding.setUid(user.getId());
            caBinding.setCreatedAt(now);
            caBindingService.save(caBinding);
            return new ResponseCaDTO(genResponse, requestCertDTO.getCaUuid(), requestCertDTO.getAllowSubCa());
        }
        return null;
    }

    @Override
    public ResponseCaDTO renewCa(String oldCaUuid, Integer expiry, String owner) throws Exception {
        QueryWrapper<User> userQueryWrapper = new QueryWrapper<>();
        userQueryWrapper.eq("username", owner)
                        .eq("deleted", false);
        User user = userService.getOne(userQueryWrapper);
        if ( user == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The user does not exist.");
        }
        QueryWrapper<Ca> caQueryWrapper = new QueryWrapper<>();
        caQueryWrapper.eq("uuid", oldCaUuid)
                    .eq("deleted", false);
        Ca ca = this.getOne(caQueryWrapper);
        if ( ca == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The CA does not exist.");
        }
        if (
                !Objects.equals( ca.getOwner(), user.getId() ) &&
                user.getRole() != AccountTypeConstant.SUPERADMIN.getAccountType()
        ) {
            throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(), "The CA is not yours.");
        }
        CaRenewRequest caRenewRequest = new CaRenewRequest(ca, expiry)
                .setExtensions(pkiExtensions.options())
                .setParentCaUuid(ca.getParentCa());
        if ( ca.getParentCa() != null ) {
            caQueryWrapper.clear();
            caQueryWrapper.eq("uuid", ca.getParentCa())
                    .eq("deleted", false);
            Ca parentCa = this.getOne(caQueryWrapper);
            if ( parentCa == null ) {
                throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The parent CA does not exist.");
            }
            int levels = subCaLevels(parentCa);
            if ( levels == 0 ) {
                throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(), "The parent CA does not allow sub CA.");
            }
            // Issued by older versions one level too deep: its own certificates are valid, those of its sub CAs never were
            caRenewRequest.setAllowSubCa(ca.getAllowSubCa() && levels > 1);
            ca.setAllowSubCa(caRenewRequest.getAllowSubCa());
            caRenewRequest.setParentCa(parentCa.getCert());
            caRenewRequest.setParentCaPrivkey(EncryptAndDecryptUtils.decrypt(parentCa.getPrivkey()));
        }
        GenResponse genResponse = CaGenerator.renewCaCertificate(caRenewRequest);
        // Keep the replaced version revocable even if it predates the serial table
        revocationService.recordSerial(RevocationService.CA, oldCaUuid, ca.getCert());
        ca.setCert(genResponse.getCert());
        ca.setNotBefore(genResponse.getNotBefore());
        ca.setNotAfter(genResponse.getNotAfter());
        ca.setModifiedAt(LocalDateTime.now());
        UpdateWrapper<Ca> caUpdateWrapper = new UpdateWrapper<>();
        caUpdateWrapper.eq("uuid", oldCaUuid);
        boolean result = this.update(ca, caUpdateWrapper);
        if ( result ) {
            revocationService.recordSerial(RevocationService.CA, oldCaUuid, ca.getCert());
            genResponse.setPrivkey(null);
            return new ResponseCaDTO(genResponse, ca.getParentCa(), ca.getAllowSubCa());
        }
        return null;
    }

    /** Whether a CA was imported and its issuer is not on this platform */
    private static boolean issuedElsewhere(Ca ca) {
        if ( ca.getParentCa() != null ) {
            return false;
        }
        try {
            return !CertUtils.isSelfSigned(CertUtils.parseCertificate(ca.getCert()));
        } catch ( Exception e ) {
            // One unreadable certificate must not break the list
            return false;
        }
    }

    /**
     * How many levels of CAs may still be issued below a CA, given the path lengths of its whole chain
     */
    private int subCaLevels(Ca ca) throws Exception {
        int levels = Integer.MAX_VALUE;
        Set<String> seen = new HashSet<>();
        for ( Ca c = ca; c != null && seen.add(c.getUuid()); c = c.getParentCa() == null ? null
                : this.getOne(new QueryWrapper<Ca>().eq("uuid", c.getParentCa())) ) {
            Integer pathLen = CertUtils.getPathLen(CertUtils.parseCertificate(c.getCert()));
            if ( pathLen != null ) {
                levels = Math.min(levels, pathLen - (seen.size() - 1));
            }
        }
        return Math.max(levels, 0);
    }

    @Override
    public Boolean deleteCa(String uuid, String owner) {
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
        Ca ca = this.getOne(caQueryWrapper);
        if ( ca == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The CA does not exist.");
        }
        if (
                Objects.equals( ca.getOwner(), user.getId() ) ||
                user.getRole() == AccountTypeConstant.SUPERADMIN.getAccountType()
        ) {
            ca.setModifiedAt(LocalDateTime.now());
            ca.setDeleted(true);
            return this.update(ca, caQueryWrapper);
        }
        throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(), "The CA is not yours.");
    }

    @Override
    public List<String> revokeCa(String uuid, String owner, int reason, LocalDateTime invalidityDate) {
        User user = userService.getOne(new QueryWrapper<User>().eq("username", owner).eq("deleted", false));
        if ( user == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The user does not exist.");
        }
        Ca ca = this.getOne(new QueryWrapper<Ca>().eq("uuid", uuid).eq("deleted", false));
        if ( ca == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The CA does not exist.");
        }
        Ca parent = ca.getParentCa() == null ? null
                : this.getOne(new QueryWrapper<Ca>().eq("uuid", ca.getParentCa()));
        boolean allowed = user.getRole() == AccountTypeConstant.SUPERADMIN.getAccountType()
                || Objects.equals(ca.getOwner(), user.getId())
                || (parent != null && Objects.equals(parent.getOwner(), user.getId()));
        if ( !allowed ) {
            throw new ParamValidateException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(), "The CA is not yours.");
        }
        // Every version carries the same key, so all of them go on the parent's CRL
        List<String> revoked = revocationService.revoke(RevocationService.CA, uuid, reason, invalidityDate,
                user.getId(), true);
        // A revoked CA must not issue any more
        this.update(new UpdateWrapper<Ca>().eq("uuid", uuid).set("available", false)
                .set("modified_at", LocalDateTime.now()));
        return revoked;
    }

    @Override
    public Long countCa(String owner, Integer status) {
        QueryWrapper<User> userQueryWrapper = new QueryWrapper<>();
        userQueryWrapper.eq("username", owner)
                .eq("deleted", false);
        User user = userService.getOne(userQueryWrapper);
        if ( user == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The user does not exist.");
        }
        if ( status == 1 ) {
            return this.count(new QueryWrapper<Ca>().eq("owner", user.getId()).eq("deleted", false).eq("available", true));
        } else if ( status == 0 ) {
            return this.count(new QueryWrapper<Ca>().eq("owner", user.getId()).eq("deleted", false).eq("available", false));
        }
        return this.count(new QueryWrapper<Ca>().eq("owner", user.getId()).eq("deleted", false));
    }

    @Override
    public Long countAllCa(Integer status) {
        if ( status == 1 ) {
            return this.count(new QueryWrapper<Ca>().eq("deleted", false).eq("available", true));
        } else if ( status == 0 ) {
            return this.count(new QueryWrapper<Ca>().eq("deleted", false).eq("available", false));
        }
        return this.count(new QueryWrapper<Ca>().eq("deleted", false));
    }

    /**
     * New CA keys on elliptic curves must use P-384 or P-521; P-256 is not offered for CAs
     *
     * @param algorithm key algorithm of the new CA
     * @param keySize   requested key size
     */
    static void checkCaKey(String algorithm, Integer keySize) {
        if ( "EC".equalsIgnoreCase(algorithm) && (keySize == null || keySize < 320) ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(),
                    "EC CA keys must use P-384 or P-521.");
        }
    }

    @Override
    public PlatformCaLookup platformCaLookup(String username) {
        User user = userService.getOne(new QueryWrapper<User>().eq("username", username).eq("deleted", false));
        if ( user == null ) {
            return PlatformCaLookup.NONE;
        }
        boolean superadmin = Objects.equals(user.getRole(), AccountTypeConstant.SUPERADMIN.getAccountType());
        return new PlatformCaLookup() {
            private record Entry(X509CertificateHolder cert, Ca ca, boolean accessible) {
            }

            private List<Entry> entries;

            private List<Entry> entries() {
                if ( entries != null ) {
                    return entries;
                }
                Set<String> bound = caBindingService.list(new QueryWrapper<CaBinding>().select("ca_uuid").eq("uid", user.getId()))
                        .stream().map(CaBinding::getCaUuid).collect(Collectors.toSet());
                entries = new ArrayList<>();
                for (Ca ca : list(new QueryWrapper<Ca>()
                        .select("uuid", "cert", "owner", "comment", "available")
                        .eq("deleted", false))) {
                    try {
                        entries.add(new Entry(CertUtils.parseCertificate(ca.getCert()), ca,
                                superadmin || Objects.equals(ca.getOwner(), user.getId())
                                        || (Boolean.TRUE.equals(ca.getAvailable()) && bound.contains(ca.getUuid()))));
                    } catch (Exception e) {
                        log.warn("Skipping CA {} with an unreadable certificate", ca.getUuid());
                    }
                }
                return entries;
            }

            private Match match(Entry e) {
                return new Match(e.cert(), e.accessible()
                        ? new CertChainDTO.PlatformCa(true, e.ca().getUuid(), e.ca().getComment(), e.ca().getAvailable())
                        : new CertChainDTO.PlatformCa(false, null, null, null));
            }

            @Override
            public Match findIssuer(X509CertificateHolder cert) {
                for (Entry e : entries()) {
                    if ( e.cert().getSubject().equals(cert.getIssuer())
                            && CertAnalyzer.verifySignature(cert, e.cert()) ) {
                        return match(e);
                    }
                }
                return null;
            }

            @Override
            public Match identify(X509CertificateHolder cert) {
                for (Entry e : entries()) {
                    if ( e.cert().equals(cert) ) {
                        return match(e);
                    }
                }
                return null;
            }
        };
    }
}
