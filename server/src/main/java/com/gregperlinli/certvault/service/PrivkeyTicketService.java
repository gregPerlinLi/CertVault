package com.gregperlinli.certvault.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.gregperlinli.certvault.config.properties.McpProperties;
import com.gregperlinli.certvault.config.properties.PkiProperties;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.entities.Certificate;
import com.gregperlinli.certvault.domain.entities.PrivkeyTicket;
import com.gregperlinli.certvault.domain.entities.User;
import com.gregperlinli.certvault.domain.exception.ParamValidateException;
import com.gregperlinli.certvault.mapper.CertificateMapper;
import com.gregperlinli.certvault.mapper.PrivkeyTicketMapper;
import com.gregperlinli.certvault.mapper.UserMapper;
import com.gregperlinli.certvault.service.interfaces.ICertificateService;
import com.gregperlinli.certvault.utils.AuthUtils;
import com.gregperlinli.certvault.utils.SchedulerLock;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

/**
 * One-time links to download the private key of an SSL certificate.
 * <p>
 * AI clients never receive private keys: the model provider would see them. They receive a link to a page of the
 * web UI instead, where the owner, signed in, downloads the key once. The ticket in the link is stored as a hash;
 * it expires after {@code mcp.privkey-link-ttl} and is used up by the first download.
 *
 * @author gregPerlinLi
 * @since 2026-12-22
 */
@Service
@Slf4j
public class PrivkeyTicketService {

    /** Path of the download page in the web UI; the ticket follows */
    public static final String PAGE = "/dashboard/privkey/";

    @Resource
    PrivkeyTicketMapper privkeyTicketMapper;

    @Resource
    CertificateMapper certificateMapper;

    @Resource
    UserMapper userMapper;

    @Resource
    ICertificateService certificateService;

    @Resource
    McpProperties mcpProperties;

    @Resource
    PkiProperties pkiProperties;

    @Resource
    SchedulerLock schedulerLock;

    /**
     * A new link
     *
     * @param ticket the raw ticket, only ever in the link
     * @param url    absolute URL of the download page, or a path when no base URL is configured
     */
    public record Link(String ticket, String url, LocalDateTime expiresAt) {
    }

    /**
     * What a ticket gives access to, shown before the download
     */
    public record Info(String certUuid, String comment, String algorithm, Integer keySize,
                       LocalDateTime notAfter, LocalDateTime expiresAt) {
    }

    /**
     * Create a link for a certificate the user may export the key of
     *
     * @param username     user who will download it
     * @param certUuid     SSL certificate
     * @param apiTokenUuid token that asked for it
     * @return the link
     */
    public Link create(String username, String certUuid, String apiTokenUuid) {
        User user = user(username);
        // Same ownership rules as a key export (throws when not allowed)
        certificateService.getCertificateCert(certUuid, username);
        String raw = AuthUtils.randomToken(32);
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.MILLIS);
        PrivkeyTicket ticket = new PrivkeyTicket();
        ticket.setTicketHash(AuthUtils.sha256(raw));
        ticket.setCertUuid(certUuid);
        ticket.setUid(user.getId());
        ticket.setApiTokenUuid(apiTokenUuid);
        ticket.setCreatedAt(now);
        ticket.setExpiresAt(now.plus(mcpProperties.getPrivkeyLinkTtl()));
        privkeyTicketMapper.insert(ticket);
        return new Link(raw, baseUrl() + PAGE + raw, ticket.getExpiresAt());
    }

    /**
     * Look at a ticket without using it
     *
     * @param username signed in user
     * @param raw      ticket
     * @return the certificate it unlocks
     */
    public Info inspect(String username, String raw) {
        PrivkeyTicket ticket = usable(username, raw);
        Certificate cert = certificateMapper.selectOne(new QueryWrapper<Certificate>()
                .select("uuid", "comment", "algorithm", "key_size", "not_after")
                .eq("uuid", ticket.getCertUuid()).eq("deleted", false), false);
        if ( cert == null ) {
            throw gone("The certificate no longer exists.");
        }
        return new Info(cert.getUuid(), cert.getComment(), cert.getAlgorithm(), cert.getKeySize(), cert.getNotAfter(),
                ticket.getExpiresAt());
    }

    /**
     * Use a ticket up and return the private key (Base64 of the PEM)
     *
     * @param username signed in user
     * @param raw      ticket
     * @return the key and the certificate it belongs to
     */
    public Redeemed redeem(String username, String raw) throws Exception {
        PrivkeyTicket ticket = usable(username, raw);
        LocalDateTime now = LocalDateTime.now();
        // Only one request can use it, even across replicas
        int used = privkeyTicketMapper.update(null, new UpdateWrapper<PrivkeyTicket>()
                .eq("id", ticket.getId()).isNull("used_at").gt("expires_at", now).set("used_at", now));
        if ( used != 1 ) {
            throw gone("This link has already been used.");
        }
        String key = certificateService.getCertificatePrivkeyOf(ticket.getCertUuid(), username);
        return new Redeemed(ticket.getCertUuid(), key);
    }

    /**
     * A used ticket
     *
     * @param certUuid certificate
     * @param privkey  Base64 of the PEM private key
     */
    public record Redeemed(String certUuid, String privkey) {
    }

    /**
     * Delete tickets that expired a day ago (used ones included)
     */
    @Scheduled(cron = "${mcp.ticket-cleanup-cron:0 15 * * * *}")
    public void cleanup() {
        schedulerLock.runExclusively("privkey-ticket-cleanup", Duration.ofMinutes(30), () -> {
            int n = privkeyTicketMapper.delete(new QueryWrapper<PrivkeyTicket>()
                    .lt("expires_at", LocalDateTime.now().minusDays(1)));
            if ( n > 0 ) {
                log.info("Deleted {} expired private key links", n);
            }
        });
    }

    private PrivkeyTicket usable(String username, String raw) {
        if ( raw == null || raw.isBlank() || raw.length() > 100 ) {
            throw gone("This link is not valid.");
        }
        PrivkeyTicket ticket = privkeyTicketMapper.selectOne(new QueryWrapper<PrivkeyTicket>()
                .eq("ticket_hash", AuthUtils.sha256(raw.trim())), false);
        if ( ticket == null ) {
            throw gone("This link is not valid.");
        }
        User user = user(username);
        if ( !ticket.getUid().equals(user.getId()) ) {
            // Same answer as an unknown ticket: do not confirm that it exists
            log.warn("User [{}] tried to use a private key link of user #{}", username, ticket.getUid());
            throw gone("This link is not valid.");
        }
        if ( ticket.getUsedAt() != null ) {
            throw gone("This link has already been used.");
        }
        if ( ticket.getExpiresAt().isBefore(LocalDateTime.now()) ) {
            throw gone("This link has expired.");
        }
        return ticket;
    }

    private User user(String username) {
        User user = userMapper.selectOne(new QueryWrapper<User>().eq("username", username).eq("deleted", false));
        if ( user == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The user does not exist.");
        }
        return user;
    }

    private String baseUrl() {
        String base = pkiProperties.getServerBaseUrl();
        return base == null ? "" : base.replaceAll("/+$", "");
    }

    private static ParamValidateException gone(String message) {
        return new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), message);
    }
}
