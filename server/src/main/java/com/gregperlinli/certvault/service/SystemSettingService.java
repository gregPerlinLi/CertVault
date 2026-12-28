package com.gregperlinli.certvault.service;

import com.gregperlinli.certvault.certificate.PkiExtensions;
import com.gregperlinli.certvault.config.properties.AuditProperties;
import com.gregperlinli.certvault.config.properties.AuthProperties;
import com.gregperlinli.certvault.config.properties.BrandingProperties;
import com.gregperlinli.certvault.config.properties.McpProperties;
import com.gregperlinli.certvault.config.properties.OAuthServerProperties;
import com.gregperlinli.certvault.config.properties.PkiProperties;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.entities.SystemSetting;
import com.gregperlinli.certvault.domain.exception.ParamValidateException;
import com.gregperlinli.certvault.mapper.SystemSettingMapper;
import com.gregperlinli.certvault.security.PasskeyService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.URI;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * Settings superadmins can change in the web UI. A stored value takes precedence over the environment variable and is
 * written into the same properties objects, so it applies without a restart; other replicas follow within seconds.
 * <p>
 * Keys, addresses and what is wired at startup (database, MCP and OAuth endpoints, OIDC, CORS) stay in the environment.
 *
 * @author gregPerlinLi
 * @since 2026-12-25
 */
@Slf4j
@Service
public class SystemSettingService implements SmartInitializingSingleton {

    public enum Type { BOOLEAN, INTEGER, DURATION, TEXT, LIST, IMAGE }

    private static final int MAX_LENGTH = 2000;
    /** 40 KB as Base64 */
    private static final int MAX_IMAGE_LENGTH = 60_000;

    /**
     * A setting as shown in the web UI
     *
     * @param value        value in effect
     * @param defaultValue value from the environment or the built-in default
     * @param overridden   whether the value was set in the web UI
     * @param min          lowest number, or seconds of a duration
     * @param max          highest number, or seconds of a duration
     */
    public record Setting(String key, String group, Type type, String env, String value, String defaultValue,
                          boolean overridden, Long min, Long max, String updatedBy, LocalDateTime updatedAt) {
    }

    /** What changed, for the audit log; an uploaded image is only described */
    public record Change(String key, String from, String to) {
        @Override
        public String toString() {
            return key + ": \"" + from + "\" -> \"" + to + "\"";
        }
    }

    /** normalize throws IllegalArgumentException with a message for the user */
    private record Definition(String key, String group, Type type, String env, Long min, Long max,
                              Supplier<String> getter, Consumer<String> setter, UnaryOperator<String> normalize) {
    }

    private final Map<String, Definition> definitions = new LinkedHashMap<>();
    /** Values from the environment, read before any stored value is applied */
    private final Map<String, String> defaults = new HashMap<>();
    /** Values last put into effect */
    private final Map<String, String> applied = new java.util.concurrent.ConcurrentHashMap<>();

    private final SystemSettingMapper mapper;
    private final PkiExtensions pkiExtensions;
    private final PasskeyService passkeyService;
    private final TransactionTemplate transactions;

    public SystemSettingService(SystemSettingMapper mapper, PkiExtensions pkiExtensions, PasskeyService passkeyService,
                                TransactionTemplate transactions, AuthProperties auth, AuditProperties audit,
                                McpProperties mcp, OAuthServerProperties oauth, PkiProperties pki,
                                BrandingProperties branding) {
        this.mapper = mapper;
        this.pkiExtensions = pkiExtensions;
        this.passkeyService = passkeyService;
        this.transactions = transactions;

        text("branding.name", "branding", "BRANDING_NAME", branding::getName, branding::setName, v -> {
            require(!v.isEmpty() && v.length() <= 40, "needs 1 to 40 characters");
            return v;
        });
        image("branding.logo", "branding", "BRANDING_LOGO", branding::getLogo, branding::setLogo);

        duration("auth.jwt.access-token-ttl", "session", "AUTH_ACCESS_TOKEN_TTL", 60, 86400,
                auth.getJwt()::getAccessTokenTtl, auth.getJwt()::setAccessTokenTtl);
        duration("auth.refresh-token.ttl", "session", "AUTH_REFRESH_TOKEN_TTL", 300, 31536000,
                auth.getRefreshToken()::getTtl, auth.getRefreshToken()::setTtl);
        integer("auth.session.retention-days", "session", "AUTH_SESSION_RETENTION_DAYS", 0, 36500,
                auth.getSession()::getRetentionDays, auth.getSession()::setRetentionDays);

        AuthProperties.Passkey passkey = auth.getPasskey();
        bool("auth.passkey.enabled", "passkey", "AUTH_PASSKEY_ENABLED", passkey::isEnabled, passkey::setEnabled);
        text("auth.passkey.rp-id", "passkey", "AUTH_PASSKEY_RP_ID", passkey::getRpId, passkey::setRpId,
                SystemSettingService::domain);
        text("auth.passkey.rp-name", "passkey", "AUTH_PASSKEY_RP_NAME", passkey::getRpName, passkey::setRpName, v -> {
            require(!v.isEmpty() && v.length() <= 64, "needs 1 to 64 characters");
            return v;
        });
        list("auth.passkey.origins", "passkey", "AUTH_PASSKEY_ORIGINS", passkey::getOrigins, passkey::setOrigins,
                SystemSettingService::webAddress);

        integer("audit.retention-days", "audit", "AUDIT_RETENTION_DAYS", 0, 36500,
                audit::getRetentionDays, audit::setRetentionDays);
        bool("audit.stdout", "audit", "AUDIT_STDOUT", audit::isStdout, audit::setStdout);

        text("pki.base-url", "pki", "PKI_BASE_URL", pki::getBaseUrl, pki::setBaseUrl, SystemSettingService::address);
        text("pki.crl-base-url", "pki", "PKI_CRL_BASE_URL", pki::getCrlBaseUrl, pki::setCrlBaseUrl,
                SystemSettingService::address);
        duration("pki.crl-validity", "pki", "PKI_CRL_VALIDITY", 7200, 31536000, pki::getCrlValidity, pki::setCrlValidity);
        list("pki.policy-oids", "pki", "PKI_POLICY_OIDS", pki::getPolicyOids, pki::setPolicyOids, v -> {
            require(v.matches("[0-2](\\.(0|[1-9]\\d*))+"), "is not an OID: " + v);
            return v;
        });
        text("pki.cps-url", "pki", "PKI_CPS_URL", pki::getCpsUrl, pki::setCpsUrl, SystemSettingService::address);
        text("pki.profile-identifier", "pki", "PKI_PROFILE_IDENTIFIER", pki::getProfileIdentifier,
                pki::setProfileIdentifier, v -> {
                    require(v.isEmpty() || v.matches("[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)+"),
                            "must look like com.example.certvault");
                    return v;
                });

        integer("mcp.rate-limit-per-minute", "ai", "MCP_RATE_LIMIT_PER_MINUTE", 0, 100000,
                mcp::getRateLimitPerMinute, mcp::setRateLimitPerMinute);
        integer("mcp.issue-rate-limit-per-minute", "ai", "MCP_ISSUE_RATE_LIMIT_PER_MINUTE", 0, 100000,
                mcp::getIssueRateLimitPerMinute, mcp::setIssueRateLimitPerMinute);
        duration("mcp.privkey-link-ttl", "ai", "MCP_PRIVKEY_LINK_TTL", 60, 86400,
                mcp::getPrivkeyLinkTtl, mcp::setPrivkeyLinkTtl);
        duration("oauth-server.access-token-ttl", "ai", "OAUTH_ACCESS_TOKEN_TTL", 60, 86400,
                oauth::getAccessTokenTtl, oauth::setAccessTokenTtl);
        duration("oauth-server.refresh-token-ttl", "ai", "OAUTH_REFRESH_TOKEN_TTL", 3600, 31536000,
                oauth::getRefreshTokenTtl, oauth::setRefreshTokenTtl);
        bool("oauth-server.dcr.enabled", "ai", "OAUTH_DCR_ENABLED", oauth.getDcr()::isEnabled, oauth.getDcr()::setEnabled);
        bool("oauth-server.cimd.enabled", "ai", "OAUTH_CIMD_ENABLED", oauth.getCimd()::isEnabled, oauth.getCimd()::setEnabled);
        list("oauth-server.cimd.allowed-hosts", "ai", "OAUTH_CIMD_ALLOWED_HOSTS", oauth.getCimd()::getAllowedHosts,
                oauth.getCimd()::setAllowedHosts, v -> {
                    require(v.matches("(\\*\\.)?[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)*"), "is not a host name: " + v);
                    return v.toLowerCase(Locale.ROOT);
                });

        definitions.values().forEach(d -> defaults.put(d.key(), d.getter().get()));
        applied.putAll(defaults);
    }

    /** All beans exist and the schema is migrated, but no request is served yet */
    @Override
    public void afterSingletonsInstantiated() {
        sync();
    }

    /** Changes made on other replicas */
    @Scheduled(fixedDelay = 10_000, initialDelay = 10_000)
    public void refresh() {
        try {
            sync();
        } catch ( Exception e ) {
            log.warn("Could not read the system settings: {}", e.getMessage());
        }
    }

    public List<Setting> list() {
        Map<String, SystemSetting> stored = stored();
        return definitions.values().stream().map(d -> {
            SystemSetting row = stored.get(d.key());
            return new Setting(d.key(), d.group(), d.type(), d.env(), applied.get(d.key()), defaults.get(d.key()),
                    row != null, d.min(), d.max(), row == null ? null : row.getUpdatedBy(),
                    row == null ? null : row.getUpdatedAt());
        }).toList();
    }

    /**
     * Change settings, all or none of them
     *
     * @param values new values by key, null to go back to the environment
     * @return what changed
     */
    public synchronized List<Change> update(Map<String, String> values, String username) {
        if ( values == null || values.isEmpty() ) {
            throw invalid("Nothing to change.");
        }
        Map<String, String> target = new LinkedHashMap<>();
        values.forEach((key, value) -> {
            Definition d = definitions.get(key);
            if ( d == null ) {
                throw invalid("Unknown setting: " + key);
            }
            target.put(key, value == null ? null : normalize(d, value));
        });
        sync();
        Map<String, String> before = new HashMap<>();
        target.keySet().forEach(k -> before.put(k, applied.get(k)));
        try {
            Map<String, String> effective = new HashMap<>();
            target.forEach((k, v) -> effective.put(k, v == null ? defaults.get(k) : v));
            String problem = apply(effective);
            if ( problem != null ) {
                throw invalid(problem);
            }
            LocalDateTime now = LocalDateTime.now();
            transactions.executeWithoutResult(status -> target.forEach((k, v) -> {
                mapper.deleteById(k);
                if ( v != null ) {
                    mapper.insert(new SystemSetting(k, v, username, now));
                }
            }));
        } catch ( RuntimeException e ) {
            apply(before);
            throw e;
        }
        List<Change> changes = new ArrayList<>();
        target.keySet().forEach(k -> {
            String now = applied.get(k);
            if ( !Objects.equals(before.get(k), now) ) {
                Type type = definitions.get(k).type();
                changes.add(new Change(k, describe(type, before.get(k)), describe(type, now)));
            }
        });
        log.info("System settings changed by [{}]: {}", username, changes);
        return changes;
    }

    private synchronized void sync() {
        Map<String, SystemSetting> stored = stored();
        Map<String, String> changed = new HashMap<>();
        for ( Definition d : definitions.values() ) {
            SystemSetting row = stored.get(d.key());
            String value = defaults.get(d.key());
            if ( row != null ) {
                try {
                    value = normalize(d, row.getSettingValue());
                } catch ( ParamValidateException e ) {
                    log.warn("Ignoring the stored setting: {}", e.getMessage());
                }
            }
            if ( !Objects.equals(value, applied.get(d.key())) ) {
                changed.put(d.key(), value);
            }
        }
        if ( !changed.isEmpty() ) {
            String problem = apply(changed);
            log.info("System settings applied: {}{}", changed.keySet(), problem == null ? "" : ", but " + problem);
        }
    }

    /**
     * Put values into effect
     *
     * @return why they do not work together, else null
     */
    private String apply(Map<String, String> values) {
        values.forEach((k, v) -> {
            definitions.get(k).setter().accept(v);
            applied.put(k, v);
        });
        String problem = null;
        if ( values.keySet().stream().anyMatch(k -> k.startsWith("auth.passkey.")) ) {
            problem = passkeyService.reload();
        }
        if ( values.keySet().stream().anyMatch(k -> k.startsWith("pki.")) ) {
            try {
                pkiExtensions.reload();
            } catch ( IllegalStateException | IllegalArgumentException e ) {
                problem = e.getMessage();
            }
        }
        return problem;
    }

    private Map<String, SystemSetting> stored() {
        Map<String, SystemSetting> rows = new HashMap<>();
        mapper.selectList(null).forEach(r -> rows.put(r.getSettingKey(), r));
        return rows;
    }

    private static String normalize(Definition d, String value) {
        try {
            String v = d.normalize().apply(value.trim());
            require(v.length() <= (d.type() == Type.IMAGE ? MAX_IMAGE_LENGTH : MAX_LENGTH), "is too long");
            return v;
        } catch ( IllegalArgumentException e ) {
            throw invalid(d.key() + " " + e.getMessage());
        }
    }

    // ---- definitions ----

    private void add(Definition d) {
        definitions.put(d.key(), d);
    }

    private void bool(String key, String group, String env, Supplier<Boolean> getter, Consumer<Boolean> setter) {
        add(new Definition(key, group, Type.BOOLEAN, env, null, null, () -> String.valueOf(getter.get()),
                v -> setter.accept(Boolean.valueOf(v)), v -> {
            require(v.equals("true") || v.equals("false"), "must be true or false");
            return v;
        }));
    }

    private void integer(String key, String group, String env, long min, long max, Supplier<Integer> getter,
                         Consumer<Integer> setter) {
        add(new Definition(key, group, Type.INTEGER, env, min, max, () -> String.valueOf(getter.get()),
                v -> setter.accept(Integer.valueOf(v)), v -> {
            require(v.matches("\\d{1,9}"), "must be a whole number");
            int n = Integer.parseInt(v);
            require(n >= min && n <= max, "must be between " + min + " and " + max);
            return String.valueOf(n);
        }));
    }

    private void duration(String key, String group, String env, long min, long max, Supplier<Duration> getter,
                          Consumer<Duration> setter) {
        add(new Definition(key, group, Type.DURATION, env, min, max, () -> format(getter.get()),
                v -> setter.accept(DurationStyle.detectAndParse(v)), v -> {
            require(v.matches("\\d{1,9}[smhd]"), "must look like 30s, 15m, 1h or 7d");
            Duration parsed = DurationStyle.detectAndParse(v);
            require(parsed.toSeconds() >= min && parsed.toSeconds() <= max,
                    "must be between " + format(Duration.ofSeconds(min)) + " and " + format(Duration.ofSeconds(max)));
            return format(parsed);
        }));
    }

    private void text(String key, String group, String env, Supplier<String> getter, Consumer<String> setter,
                      UnaryOperator<String> normalize) {
        add(new Definition(key, group, Type.TEXT, env, null, null, () -> getter.get() == null ? "" : getter.get().trim(),
                setter, normalize));
    }

    private void image(String key, String group, String env, Supplier<String> getter, Consumer<String> setter) {
        add(new Definition(key, group, Type.IMAGE, env, null, null, () -> getter.get() == null ? "" : getter.get().trim(),
                setter, v -> {
            require(v.isEmpty() || v.matches("https://[^\\s/]+(/\\S*)?")
                            || v.matches("data:image/(png|jpeg|webp|svg\\+xml);base64,[A-Za-z0-9+/]+=*"),
                    "must be a PNG, JPEG, WebP or SVG image, or an address starting with https://");
            return v;
        }));
    }

    private static String describe(Type type, String value) {
        return type == Type.IMAGE && value.startsWith("data:")
                ? value.substring(5, Math.max(5, value.indexOf(';'))) + ", " + value.length() * 3 / 4 / 1024 + " KB" : value;
    }

    private void list(String key, String group, String env, Supplier<List<String>> getter, Consumer<List<String>> setter,
                      UnaryOperator<String> normalizeItem) {
        add(new Definition(key, group, Type.LIST, env, null, null,
                () -> getter.get() == null ? "" : String.join(",", split(String.join(",", getter.get()))),
                v -> setter.accept(split(v)),
                v -> String.join(",", split(v).stream().map(normalizeItem).distinct().toList())));
    }

    private static List<String> split(String v) {
        return Arrays.stream(v.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    /** Largest unit without a remainder, e.g. 7d, 90m */
    static String format(Duration d) {
        long s = d.toSeconds();
        return s % 86400 == 0 ? s / 86400 + "d" : s % 3600 == 0 ? s / 3600 + "h" : s % 60 == 0 ? s / 60 + "m" : s + "s";
    }

    private static String domain(String v) {
        require(v.isEmpty() || v.matches("[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)*") && !v.matches("[0-9.]+"),
                "must be a domain such as example.com, without https://");
        return v.toLowerCase(Locale.ROOT);
    }

    /** Scheme, host and port only */
    private static String webAddress(String v) {
        String url = address(v);
        require(url.matches("https?://[^/]+"), "needs addresses without a path, such as https://cv.example.com: " + v);
        return url;
    }

    private static String address(String v) {
        if ( v.isEmpty() ) {
            return v;
        }
        String url = v.replaceAll("/+$", "");
        URI uri;
        try {
            uri = URI.create(url);
        } catch ( IllegalArgumentException e ) {
            throw new IllegalArgumentException("is not a valid address: " + v);
        }
        require(("https".equals(uri.getScheme()) || "http".equals(uri.getScheme())) && uri.getHost() != null
                        && url.chars().allMatch(c -> c > 32 && c < 127),
                "needs a full address starting with https:// or http://, not: " + v);
        return url;
    }

    private static void require(boolean ok, String message) {
        if ( !ok ) {
            throw new IllegalArgumentException(message);
        }
    }

    private static ParamValidateException invalid(String message) {
        return new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), message);
    }
}
