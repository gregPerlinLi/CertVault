package com.gregperlinli.certvault.security;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.gregperlinli.certvault.config.properties.AuthProperties;
import com.gregperlinli.certvault.config.properties.PkiProperties;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.dto.PasskeyDTO;
import com.gregperlinli.certvault.domain.entities.Passkey;
import com.gregperlinli.certvault.domain.entities.PasskeyChallenge;
import com.gregperlinli.certvault.domain.entities.User;
import com.gregperlinli.certvault.domain.exception.LoginException;
import com.gregperlinli.certvault.domain.exception.ParamValidateException;
import com.gregperlinli.certvault.mapper.PasskeyChallengeMapper;
import com.gregperlinli.certvault.mapper.PasskeyMapper;
import com.gregperlinli.certvault.mapper.UserMapper;
import com.gregperlinli.certvault.utils.AuthUtils;
import com.webauthn4j.WebAuthnManager;
import com.webauthn4j.converter.AttestedCredentialDataConverter;
import com.webauthn4j.converter.util.ObjectConverter;
import com.webauthn4j.credential.CredentialRecordImpl;
import com.webauthn4j.data.*;
import com.webauthn4j.data.attestation.statement.COSEAlgorithmIdentifier;
import com.webauthn4j.data.attestation.statement.NoneAttestationStatement;
import com.webauthn4j.data.client.CollectedClientData;
import com.webauthn4j.data.client.Origin;
import com.webauthn4j.data.client.challenge.DefaultChallenge;
import com.webauthn4j.server.ServerProperty;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Passkeys (WebAuthn): registration, sign-in and confirmation of sensitive operations.
 * <p>
 * Challenges are not stored when they are handed out: each carries its expiry and a MAC over what it is for, so any
 * replica can check it and anonymous requests write nothing. Answered ones are remembered until they expire.
 *
 * @author gregPerlinLi
 * @since 2026-12-25
 */
@Service
@Slf4j
public class PasskeyService {

    private static final Duration CHALLENGE_TTL = Duration.ofMinutes(5);
    /** The sign-in page keeps a challenge open for the browser's autofill */
    private static final Duration LOGIN_CHALLENGE_TTL = Duration.ofMinutes(15);
    private static final int NONCE = 16;
    private static final int MAC = 32;
    private static final int MAX_PER_USER = 20;
    private static final int MAX_NAME = 100;

    private static final List<PublicKeyCredentialParameters> ALGORITHMS = List.of(
            new PublicKeyCredentialParameters(PublicKeyCredentialType.PUBLIC_KEY, COSEAlgorithmIdentifier.ES256),
            new PublicKeyCredentialParameters(PublicKeyCredentialType.PUBLIC_KEY, COSEAlgorithmIdentifier.EdDSA),
            new PublicKeyCredentialParameters(PublicKeyCredentialType.PUBLIC_KEY, COSEAlgorithmIdentifier.RS256));

    /** Common passkey providers by AAGUID, only used for display */
    private static final Map<String, String> PROVIDERS = Map.of(
            "fbfc3007-154e-4ecc-8c0b-6e020557d7bd", "iCloud Keychain",
            "dd4ec289-e01d-41c9-bb89-70fa845d4bf2", "iCloud Keychain",
            "ea9b8d66-4d01-1d21-3ce4-b6b48cb575d4", "Google Password Manager",
            "adce0002-35bc-c60a-648b-0b25f1f05503", "Chrome on Mac",
            "08987058-cadc-4b81-b6e1-30de50dcbe96", "Windows Hello",
            "9ddd1817-af5a-4672-a2b9-3e3dd95000a9", "Windows Hello",
            "6028b017-b1d4-4c02-b4b3-afcdafc96bb2", "Windows Hello",
            "bada5566-a7aa-401f-bd96-45619a55120d", "1Password",
            "d548826e-79b4-db40-a3d8-11116f7e8349", "Bitwarden",
            "53414d53-554e-4700-0000-000000000000", "Samsung Pass");

    private static final SecureRandom RANDOM = new SecureRandom();

    private final ObjectConverter converter = new ObjectConverter();
    private final WebAuthnManager manager = WebAuthnManager.createNonStrictWebAuthnManager(converter);
    private final AttestedCredentialDataConverter credentialConverter = new AttestedCredentialDataConverter(converter);

    @Resource
    PasskeyMapper passkeyMapper;

    @Resource
    PasskeyChallengeMapper passkeyChallengeMapper;

    @Resource
    UserMapper userMapper;

    @Resource
    AuthProperties authProperties;

    @Resource
    PkiProperties pkiProperties;

    @Resource
    byte[] cookieEncryptionKey;

    /** Null when passkeys are not available */
    private volatile String rpId;
    private volatile Set<Origin> origins = Set.of();

    /** What a challenge may be used for */
    private enum Purpose { LOGIN, REGISTER, CONFIRM }

    /**
     * A failed passkey sign-in
     */
    public static class PasskeyLoginException extends RuntimeException {
        private final String username;

        PasskeyLoginException(String username, String message) {
            super(message);
            this.username = username;
        }

        /** Owner of the passkey, null when it is not known */
        public String username() {
            return username;
        }
    }

    /**
     * Read the configuration, at startup and after it was changed
     *
     * @return why passkeys are not available although they are enabled, else null
     */
    @PostConstruct
    public String reload() {
        AuthProperties.Passkey cfg = authProperties.getPasskey();
        if ( !cfg.isEnabled() ) {
            rpId = null;
            origins = Set.of();
            return null;
        }
        List<String> allowed = cfg.getOrigins().stream().map(String::trim).filter(o -> !o.isEmpty()).toList();
        if ( allowed.isEmpty() && pkiProperties.getServerBaseUrl() != null && !pkiProperties.getServerBaseUrl().isBlank() ) {
            allowed = List.of(pkiProperties.getServerBaseUrl().trim());
        }
        String problem = null;
        String id = cfg.getRpId() == null ? "" : cfg.getRpId().trim().toLowerCase(Locale.ROOT);
        Set<Origin> parsed = new LinkedHashSet<>();
        try {
            for ( String o : allowed ) {
                if ( !o.matches("(?i)https?://.+") ) {
                    problem = "auth.passkey.origins needs full addresses such as https://cv.example.com, not: " + o
                            + " (a bare domain belongs in auth.passkey.rp-id)";
                    break;
                }
                URI uri = URI.create(o);
                String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
                if ( id.isEmpty() ) {
                    id = host;
                }
                if ( host.isEmpty() || host.matches("[0-9.]+") || host.contains(":") ) {
                    problem = "browsers need a host name, not an IP address: " + o;
                } else if ( !"https".equals(uri.getScheme()) && !host.equals("localhost") ) {
                    problem = "browsers need https: " + o;
                } else if ( !host.equals(id) && !host.endsWith("." + id) ) {
                    problem = o + " is not within the domain " + id;
                }
                parsed.add(Origin.create(uri.getScheme() + "://" + host + (uri.getPort() < 0 ? "" : ":" + uri.getPort())));
            }
        } catch ( IllegalArgumentException e ) {
            problem = e.getMessage();
        }
        if ( allowed.isEmpty() ) {
            problem = "SERVER_BASE_URL is not set";
        }
        if ( problem != null ) {
            rpId = null;
            origins = Set.of();
            log.warn("Passkeys are not available: {}", problem);
            return problem;
        }
        origins = Set.copyOf(parsed);
        rpId = id;
        log.info("Passkeys are available for {} on {}", rpId, allowed);
        return null;
    }

    /** Domain passkeys belong to, null when they are not available */
    public String rpId() {
        return rpId;
    }

    // ---- management ----

    public long count(Integer uid) {
        return passkeyMapper.selectCount(new QueryWrapper<Passkey>().eq("uid", uid));
    }

    public List<PasskeyDTO> list(Integer uid) {
        return of(uid).stream().map(PasskeyService::dto).toList();
    }

    public PasskeyDTO rename(Integer uid, String uuid, String name) {
        Passkey passkey = own(uid, uuid);
        if ( name == null || name.isBlank() ) {
            throw invalid("The name is required.");
        }
        passkey.setName(name(name));
        passkeyMapper.update(null, new UpdateWrapper<Passkey>().eq("uuid", uuid).set("name", passkey.getName()));
        return dto(passkey);
    }

    public PasskeyDTO remove(Integer uid, String uuid) {
        Passkey passkey = own(uid, uuid);
        passkeyMapper.deleteById(uuid);
        return dto(passkey);
    }

    /** Remove every passkey of a user */
    public int removeAll(Integer uid) {
        return passkeyMapper.delete(new QueryWrapper<Passkey>().eq("uid", uid));
    }

    /** Forget answered challenges that expired */
    public void cleanup() {
        passkeyChallengeMapper.delete(new QueryWrapper<PasskeyChallenge>().lt("expires_at", LocalDateTime.now()));
    }

    // ---- registration ----

    /**
     * Options for {@code navigator.credentials.create()}. The caller has confirmed the user's identity.
     */
    public Map<String, Object> registrationOptions(User user) {
        requireAvailable();
        List<Passkey> existing = of(user.getId());
        if ( existing.size() >= MAX_PER_USER ) {
            throw invalid("An account can have at most " + MAX_PER_USER + " passkeys.");
        }
        Map<String, Object> options = new LinkedHashMap<>();
        options.put("rp", Map.of("id", rpId, "name", authProperties.getPasskey().getRpName()));
        options.put("user", Map.of("id", userHandle(user.getId(), existing), "name", user.getUsername(),
                "displayName", user.getDisplayName() == null ? user.getUsername() : user.getDisplayName()));
        options.put("challenge", challenge(Purpose.REGISTER, user.getId(), CHALLENGE_TTL));
        options.put("pubKeyCredParams", ALGORITHMS.stream()
                .map(a -> Map.of("type", "public-key", "alg", a.getAlg().getValue())).toList());
        options.put("timeout", CHALLENGE_TTL.toMillis());
        options.put("excludeCredentials", descriptors(existing));
        options.put("authenticatorSelection", Map.of("residentKey", "required", "requireResidentKey", true,
                "userVerification", "required"));
        options.put("attestation", "none");
        return options;
    }

    /**
     * Store a new passkey
     *
     * @param credential answer of the browser (RegistrationResponseJSON)
     * @param name       name, null for the name of its provider
     */
    @Transactional(rollbackFor = Exception.class)
    public PasskeyDTO register(User user, JsonNode credential, String name) {
        requireAvailable();
        List<Passkey> existing = of(user.getId());
        if ( existing.size() >= MAX_PER_USER ) {
            throw invalid("An account can have at most " + MAX_PER_USER + " passkeys.");
        }
        RegistrationData data;
        try {
            data = manager.parseRegistrationResponseJSON(json(credential));
            byte[] challenge = checkChallenge(data.getCollectedClientData(), Purpose.REGISTER, user.getId());
            manager.verify(data, new RegistrationParameters(server(challenge), ALGORITHMS, true, true));
            use(challenge);
        } catch ( RuntimeException e ) {
            log.warn("Passkey registration of [{}] failed: {}", user.getUsername(), e.toString());
            throw invalid("The passkey could not be verified. Please try again.");
        }
        var authData = data.getAttestationObject().getAuthenticatorData();
        var attested = authData.getAttestedCredentialData();
        Passkey passkey = new Passkey();
        passkey.setUuid(UUID.randomUUID().toString());
        passkey.setUid(user.getId());
        passkey.setCredentialId(base64(attested.getCredentialId()));
        passkey.setCredentialHash(AuthUtils.sha256(passkey.getCredentialId()));
        passkey.setCredentialData(base64(credentialConverter.convert(attested)));
        passkey.setUserHandle(userHandle(user.getId(), existing));
        passkey.setAaguid(attested.getAaguid().toString());
        passkey.setTransports(data.getTransports() == null ? null : data.getTransports().stream()
                .map(AuthenticatorTransport::getValue).filter(t -> t.matches("[a-z-]{1,20}")).sorted().limit(8)
                .collect(Collectors.joining(",")));
        passkey.setSignCount(authData.getSignCount());
        passkey.setBackupEligible(authData.isFlagBE());
        passkey.setBackedUp(authData.isFlagBS());
        passkey.setCreatedAt(LocalDateTime.now());
        String provider = PROVIDERS.get(passkey.getAaguid());
        passkey.setName(name != null && !name.isBlank() ? name(name) : provider != null ? provider : "Passkey");
        try {
            passkeyMapper.insert(passkey);
        } catch ( DataIntegrityViolationException e ) {
            throw invalid("This passkey is already registered.");
        }
        return dto(passkey);
    }

    // ---- authentication ----

    /**
     * Options for signing in with {@code navigator.credentials.get()}: the user picks the account in the browser
     */
    public Map<String, Object> loginOptions() {
        requireAvailable();
        return requestOptions(challenge(Purpose.LOGIN, null, LOGIN_CHALLENGE_TTL), LOGIN_CHALLENGE_TTL, List.of());
    }

    /**
     * Sign in
     *
     * @param credential answer of the browser (AuthenticationResponseJSON)
     * @return owner of the passkey
     */
    @Transactional(rollbackFor = Exception.class)
    public User login(JsonNode credential) {
        requireAvailable();
        String username = null;
        try {
            AuthenticationData data = manager.parseAuthenticationResponseJSON(json(credential));
            Passkey passkey = find(data);
            User user = passkey == null ? null : userMapper.selectById(passkey.getUid());
            if ( user == null || Boolean.TRUE.equals(user.getDeleted()) ) {
                throw new PasskeyLoginException(null, "This passkey is not registered here. It may have been removed.");
            }
            username = user.getUsername();
            verify(data, passkey, Purpose.LOGIN, null);
            return user;
        } catch ( PasskeyLoginException e ) {
            throw e;
        } catch ( RuntimeException e ) {
            log.warn("Passkey sign-in of [{}] failed: {}", username, e.toString());
            throw new PasskeyLoginException(username, "The passkey could not be verified. Please try again.");
        }
    }

    /**
     * Options for confirming a sensitive operation with one of the user's passkeys
     */
    public Map<String, Object> confirmOptions(User user) {
        requireAvailable();
        List<Passkey> existing = of(user.getId());
        if ( existing.isEmpty() ) {
            throw invalid("You have no passkey yet.");
        }
        return requestOptions(challenge(Purpose.CONFIRM, user.getId(), CHALLENGE_TTL), CHALLENGE_TTL, descriptors(existing));
    }

    /**
     * Check the answer to {@link #confirmOptions}. It counts once, for the session that asked; that stays so when the
     * operation fails afterwards, hence the separate transaction.
     *
     * @throws LoginException when it is not valid
     */
    @Transactional(rollbackFor = Exception.class, propagation = Propagation.REQUIRES_NEW)
    public void confirm(User user, JsonNode credential) {
        requireAvailable();
        try {
            AuthenticationData data = manager.parseAuthenticationResponseJSON(json(credential));
            Passkey passkey = find(data);
            if ( passkey == null || !Objects.equals(passkey.getUid(), user.getId()) ) {
                throw new IllegalArgumentException("not a passkey of this user");
            }
            verify(data, passkey, Purpose.CONFIRM, user.getId());
        } catch ( RuntimeException e ) {
            log.warn("Passkey confirmation of [{}] failed: {}", user.getUsername(), e.toString());
            throw new LoginException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(), "Passkey validation failed.");
        }
    }

    private Passkey find(AuthenticationData data) {
        return passkeyMapper.selectOne(new QueryWrapper<Passkey>()
                .eq("credential_hash", AuthUtils.sha256(base64(data.getCredentialId()))));
    }

    private void verify(AuthenticationData data, Passkey passkey, Purpose purpose, Integer uid) {
        byte[] handle = data.getUserHandle();
        // Always present when the user picked the account in the browser
        if ( handle == null ? purpose == Purpose.LOGIN : !base64(handle).equals(passkey.getUserHandle()) ) {
            throw new IllegalArgumentException("user handle does not match");
        }
        byte[] challenge = checkChallenge(data.getCollectedClientData(), purpose, uid);
        CredentialRecordImpl stored = new CredentialRecordImpl(new NoneAttestationStatement(), true,
                passkey.getBackupEligible(), passkey.getBackedUp(), passkey.getSignCount(),
                credentialConverter.convert(Base64.getUrlDecoder().decode(passkey.getCredentialData())),
                null, null, null, null);
        manager.verify(data, new AuthenticationParameters(server(challenge), stored, null, true, true));
        use(challenge);
        passkeyMapper.update(null, new UpdateWrapper<Passkey>().eq("uuid", passkey.getUuid())
                .set("sign_count", data.getAuthenticatorData().getSignCount())
                .set("backed_up", data.getAuthenticatorData().isFlagBS())
                .set("last_used_at", LocalDateTime.now()));
    }

    private Map<String, Object> requestOptions(String challenge, Duration timeout, List<Map<String, Object>> allowed) {
        Map<String, Object> options = new LinkedHashMap<>();
        options.put("challenge", challenge);
        options.put("rpId", rpId);
        options.put("timeout", timeout.toMillis());
        options.put("allowCredentials", allowed);
        options.put("userVerification", "required");
        return options;
    }

    // ---- challenges: nonce | expiry | MAC(purpose, user, session, nonce, expiry) ----

    private String challenge(Purpose purpose, Integer uid, Duration ttl) {
        byte[] nonce = new byte[NONCE];
        RANDOM.nextBytes(nonce);
        byte[] head = ByteBuffer.allocate(NONCE + Long.BYTES).put(nonce)
                .putLong(Instant.now().plus(ttl).toEpochMilli()).array();
        return base64(ByteBuffer.allocate(head.length + MAC).put(head).put(mac(scope(purpose, uid), head)).array());
    }

    private byte[] checkChallenge(CollectedClientData clientData, Purpose purpose, Integer uid) {
        byte[] value = clientData == null ? new byte[0] : clientData.getChallenge().getValue();
        int head = NONCE + Long.BYTES;
        if ( value.length != head + MAC || !MessageDigest.isEqual(Arrays.copyOfRange(value, head, value.length),
                mac(scope(purpose, uid), Arrays.copyOf(value, head))) ) {
            throw new IllegalArgumentException("unknown challenge");
        }
        if ( expiry(value).isBefore(Instant.now()) ) {
            throw new IllegalArgumentException("challenge expired");
        }
        return value;
    }

    /** Fails when the challenge was answered before, also on another replica */
    private void use(byte[] challenge) {
        passkeyChallengeMapper.insert(new PasskeyChallenge(AuthUtils.sha256(base64(challenge)),
                LocalDateTime.ofInstant(expiry(challenge), ZoneId.systemDefault()).plusMinutes(1)));
    }

    private static Instant expiry(byte[] challenge) {
        return Instant.ofEpochMilli(ByteBuffer.wrap(challenge).getLong(NONCE));
    }

    private static String scope(Purpose purpose, Integer uid) {
        if ( purpose == Purpose.LOGIN ) {
            return purpose.name();
        }
        String session = SecurityUtils.currentSessionId();
        if ( session == null ) {
            throw new IllegalArgumentException("passkeys need a sign-in session");
        }
        return purpose + "|" + uid + "|" + session;
    }

    private byte[] mac(String scope, byte[] data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(cookieEncryptionKey, "HmacSHA256"));
            mac.update(("certvault-passkey-v1|" + scope + "|").getBytes(StandardCharsets.UTF_8));
            return mac.doFinal(data);
        } catch ( GeneralSecurityException e ) {
            throw new IllegalStateException(e);
        }
    }

    // ---- helpers ----

    /** The same for all passkeys of a user, so that a device lists one account */
    private String userHandle(Integer uid, List<Passkey> existing) {
        return existing.isEmpty() ? base64(mac("user", String.valueOf(uid).getBytes(StandardCharsets.UTF_8)))
                : existing.getFirst().getUserHandle();
    }

    private ServerProperty server(byte[] challenge) {
        return ServerProperty.builder().origins(origins).rpId(rpId).challenge(new DefaultChallenge(challenge)).build();
    }

    private List<Passkey> of(Integer uid) {
        return passkeyMapper.selectList(new QueryWrapper<Passkey>().eq("uid", uid).orderByAsc("created_at", "uuid"));
    }

    private Passkey own(Integer uid, String uuid) {
        Passkey passkey = passkeyMapper.selectOne(new QueryWrapper<Passkey>().eq("uuid", uuid).eq("uid", uid));
        if ( passkey == null ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The passkey does not exist.");
        }
        return passkey;
    }

    private void requireAvailable() {
        if ( rpId == null ) {
            throw invalid("Passkeys are not available on this server.");
        }
    }

    private static List<Map<String, Object>> descriptors(List<Passkey> passkeys) {
        return passkeys.stream().map(p -> {
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("type", "public-key");
            d.put("id", p.getCredentialId());
            if ( p.getTransports() != null && !p.getTransports().isEmpty() ) {
                d.put("transports", List.of(p.getTransports().split(",")));
            }
            return d;
        }).toList();
    }

    private static PasskeyDTO dto(Passkey p) {
        return new PasskeyDTO(p.getUuid(), p.getName(), p.getCredentialId(), PROVIDERS.get(p.getAaguid()),
                Boolean.TRUE.equals(p.getBackedUp()), p.getCreatedAt(), p.getLastUsedAt());
    }

    private static String name(String name) {
        String trimmed = name.trim();
        return trimmed.length() > MAX_NAME ? trimmed.substring(0, MAX_NAME) : trimmed;
    }

    private static String json(JsonNode credential) {
        if ( credential == null || !credential.isObject() ) {
            throw new IllegalArgumentException("no credential");
        }
        return credential.toString();
    }

    private static String base64(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static ParamValidateException invalid(String message) {
        return new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), message);
    }
}
