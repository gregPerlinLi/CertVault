package com.gregperlinli.certvault.security;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gregperlinli.certvault.config.WebSecurityConfig;
import com.gregperlinli.certvault.config.properties.OidcProperties;
import com.gregperlinli.certvault.config.properties.PkiProperties;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.dto.OidcProviderDTO;
import com.gregperlinli.certvault.domain.entities.OidcProvider;
import com.gregperlinli.certvault.domain.entities.User;
import com.gregperlinli.certvault.domain.entities.UserIdentity;
import com.gregperlinli.certvault.domain.exception.ParamValidateException;
import com.gregperlinli.certvault.mapper.OidcProviderMapper;
import com.gregperlinli.certvault.mapper.UserIdentityMapper;
import com.gregperlinli.certvault.service.GroupService;
import com.gregperlinli.certvault.utils.EncryptAndDecryptUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.security.oauth2.client.autoconfigure.OAuth2ClientProperties;
import org.springframework.boot.security.oauth2.client.autoconfigure.OAuth2ClientPropertiesMapper;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * The providers users can sign in with: those of the environment, and those managed in the web UI, which replace the
 * former when they have the same id. Changes apply at once, on other replicas within seconds.
 *
 * @author gregPerlinLi
 * @since 2026-12-25
 */
@Slf4j
@Service
@EnableConfigurationProperties(OAuth2ClientProperties.class)
public class OidcProviderService implements ClientRegistrationRepository, SmartInitializingSingleton {

    /** Only configured in the environment, only in the web UI, or in the environment but replaced in the web UI */
    public enum Source { ENVIRONMENT, WEB, REPLACED }

    /** Fits the text column of MySQL */
    private static final int MAX_LOGO = 60_000;

    private static final String DEFAULT_GROUP_CLAIM = "groups";

    private static final Set<String> AUTH_METHODS = Set.of(ClientAuthenticationMethod.CLIENT_SECRET_BASIC.getValue(),
            ClientAuthenticationMethod.CLIENT_SECRET_POST.getValue());

    /**
     * A provider as shown to superadmins; the client secret never leaves the server
     *
     * @param problem     why it cannot be used although it is enabled, else null
     * @param linkedUsers accounts that have signed in with it
     */
    public record View(String id, Source source, boolean enabled, String name, String logo, String clientId,
                       boolean hasSecret, String scopes, String authMethod, String issuer, String authorizationUri,
                       String tokenUri, String userInfoUri, String jwkSetUri, String userNameAttribute,
                       boolean groupSync, String groupClaim, boolean groupAutoCreate, String redirectUri, String problem, long linkedUsers, String updatedBy, LocalDateTime updatedAt) {
    }

    /**
     * New values of a provider
     *
     * @param clientSecret null keeps the current one
     * @param groupSync    take over the groups of users when they sign in; turning it off ends these memberships
     */
    public record Draft(String name, String logo, Boolean enabled, String clientId, String clientSecret, String scopes,
                        String authMethod, String issuer, String authorizationUri, String tokenUri, String userInfoUri,
                        String jwkSetUri, String userNameAttribute, Boolean groupSync, String groupClaim,
                        Boolean groupAutoCreate) {
        @Override
        public String toString() {
            return "Draft[" + name + "]";
        }
    }

    /** Endpoints published by an issuer */
    public record Discovery(String issuer, String authorizationUri, String tokenUri, String userInfoUri,
                            String jwkSetUri, String authMethod) {
    }

    /** What is in effect; replaced as a whole */
    private record State(List<OidcProvider> rows, Map<String, ClientRegistration> active, List<OidcProviderDTO> login,
                         Map<String, String> problems) {
    }

    private final OidcProviderMapper mapper;
    private final UserIdentityMapper userIdentityMapper;
    private final OidcProperties oidcProperties;
    private final PkiProperties pkiProperties;
    private final GroupService groupService;
    private final Map<String, ClientRegistration> environment;
    private volatile State state;

    public OidcProviderService(OidcProviderMapper mapper, UserIdentityMapper userIdentityMapper,
                               OidcProperties oidcProperties, PkiProperties pkiProperties,
                               OAuth2ClientProperties clientProperties, GroupService groupService) {
        this.mapper = mapper;
        this.groupService = groupService;
        this.userIdentityMapper = userIdentityMapper;
        this.oidcProperties = oidcProperties;
        this.pkiProperties = pkiProperties;
        this.environment = new TreeMap<>(new OAuth2ClientPropertiesMapper(clientProperties).asClientRegistrations());
        this.state = build(List.of());
    }

    /** The schema is migrated, but no request is served yet */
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
            log.warn("Could not read the OIDC providers: {}", e.getMessage());
        }
    }

    // ---- sign-in ----

    @Override
    public ClientRegistration findByRegistrationId(String registrationId) {
        return state.active().get(registrationId);
    }

    public boolean available() {
        return !state.active().isEmpty();
    }

    /** Buttons on the sign-in page */
    public List<OidcProviderDTO> login() {
        return state.login();
    }

    /**
     * Take over the groups of a user who is signing in, if this is turned on for the provider
     *
     * @param claims what the provider says about the user
     * @return the user with the role now in effect
     */
    public User syncGroups(User user, String id, Map<String, Object> claims) {
        OidcProvider p = state.rows().stream().filter(r -> r.getProviderId().equals(id)).findFirst().orElse(null);
        if ( p == null || !Boolean.TRUE.equals(p.getGroupSync()) ) {
            return user;
        }
        List<String> names = GroupService.externalNames(claims, p.getGroupClaim());
        if ( names.isEmpty() ) {
            log.info("Provider {} sent no groups for [{}] in the claim {}", id, user.getUsername(), p.getGroupClaim());
        }
        return groupService.syncExternal(user, id, names, Boolean.TRUE.equals(p.getGroupAutoCreate()));
    }

    // ---- management ----

    public List<View> list() {
        sync();
        State now = state;
        List<View> views = new ArrayList<>();
        Map<String, OidcProvider> rows = new LinkedHashMap<>();
        now.rows().forEach(r -> rows.put(r.getProviderId(), r));
        for ( String id : listedInEnvironment() ) {
            OidcProvider row = rows.remove(id);
            views.add(row == null ? view(fromEnvironment(id), Source.ENVIRONMENT, now)
                    : view(row, Source.REPLACED, now));
        }
        rows.values().forEach(r -> views.add(view(r, Source.WEB, now)));
        return views;
    }

    /**
     * Add a provider or change one. Changing one of the environment stores a copy that replaces it.
     *
     * @param create refuse when the id is taken
     * @param actor  who does it; must not lose their own role by it
     */
    public synchronized View save(String id, boolean create, Draft draft, String username, Integer actor) {
        if ( id == null || !id.matches("[a-z0-9][a-z0-9_-]{0,49}") ) {
            throw invalid("The identifier may only have lower case letters, digits, - and _, up to 50.");
        }
        if ( draft == null ) {
            throw invalid("Nothing to save.");
        }
        OidcProvider current = mapper.selectById(id);
        boolean stored = current != null;
        boolean listed = listedInEnvironment().contains(id);
        if ( create && (stored || listed) ) {
            throw invalid("There already is a provider with this identifier.");
        }
        if ( !stored && listed ) {
            current = fromEnvironment(id);
        }
        if ( !create && current == null ) {
            throw missing();
        }
        OidcProvider row = new OidcProvider();
        row.setProviderId(id);
        row.setName(text("name", draft.name(), 100, true));
        row.setLogo(logo(draft.logo()));
        row.setEnabled(Boolean.TRUE.equals(draft.enabled()));
        row.setClientId(text("client ID", draft.clientId(), 500, true));
        List<String> scopes = Arrays.stream(text("scopes", draft.scopes(), 500, true).split("[,\\s]+"))
                .filter(s -> !s.isEmpty()).distinct().toList();
        row.setScopes(String.join(",", scopes));
        String method = draft.authMethod() == null || draft.authMethod().isBlank()
                ? ClientAuthenticationMethod.CLIENT_SECRET_BASIC.getValue() : draft.authMethod();
        if ( !AUTH_METHODS.contains(method) ) {
            throw invalid("Unknown client authentication method: " + method);
        }
        row.setAuthMethod(method);
        boolean oidc = scopes.contains("openid");
        row.setIssuer(address("issuer", draft.issuer(), false));
        row.setAuthorizationUri(address("authorization endpoint", draft.authorizationUri(), true));
        row.setTokenUri(address("token endpoint", draft.tokenUri(), true));
        // Without openid the user is only known from there; with it, from the ID token, whose signature is checked
        row.setUserInfoUri(address("user info endpoint", draft.userInfoUri(), !oidc));
        row.setJwkSetUri(address("key set (JWKS) address", draft.jwkSetUri(), oidc));
        row.setUserNameAttribute(text("user name attribute", draft.userNameAttribute(), 100, false));
        row.setGroupSync(Boolean.TRUE.equals(draft.groupSync()));
        String claim = text("group claim", draft.groupClaim(), 200, false);
        row.setGroupClaim(claim.isEmpty() ? DEFAULT_GROUP_CLAIM : claim);
        row.setGroupAutoCreate(Boolean.TRUE.equals(draft.groupAutoCreate()));
        row.setClientSecret(secret(draft, row, current));
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.MILLIS);
        row.setCreatedAt(stored ? current.getCreatedAt() : now);
        row.setUpdatedBy(username);
        row.setUpdatedAt(now);
        try {
            registration(row);
        } catch ( Exception e ) {
            throw invalid("The provider is not usable: " + e.getMessage());
        }
        if ( stored && Boolean.TRUE.equals(current.getGroupSync()) && !row.getGroupSync() ) {
            // Nothing would ever end them again
            groupService.dropProvider(id, false, actor);
        }
        if ( stored ) {
            mapper.updateById(row);
        } else {
            mapper.insert(row);
        }
        sync();
        return view(row, listed ? Source.REPLACED : Source.WEB, state);
    }

    /**
     * Delete a provider, or go back to the one of the environment. Without the latter the links to accounts go too:
     * the identifier could later belong to a provider whose subjects mean other people.
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public synchronized void remove(String id, Integer actor) {
        if ( mapper.deleteById(id) == 0 ) {
            throw missing();
        }
        boolean listed = listedInEnvironment().contains(id);
        groupService.dropProvider(id, !listed, actor);
        if ( !listed ) {
            userIdentityMapper.delete(new QueryWrapper<UserIdentity>().eq("provider", id));
        }
        sync();
    }

    /**
     * Read the endpoints an issuer publishes. Also shows whether this server can reach it.
     */
    public Discovery discover(String issuer) {
        String base = address("issuer", issuer, true).replaceAll("/\\.well-known/openid-configuration$", "")
                .replaceAll("/+$", "");
        JsonNode doc;
        try {
            SimpleClientHttpRequestFactory http = new SimpleClientHttpRequestFactory();
            http.setConnectTimeout(Duration.ofSeconds(5));
            http.setReadTimeout(Duration.ofSeconds(5));
            String body = RestClient.builder().requestFactory(http).build().get()
                    .uri(URI.create(base + "/.well-known/openid-configuration")).retrieve().body(String.class);
            doc = JsonMapper.shared().readTree(body == null ? "" : body);
        } catch ( Exception e ) {
            log.info("OIDC discovery of {} failed: {}", base, e.toString());
            throw invalid("The server could not read the configuration of " + base
                    + ". Check the address, or enter the endpoints by hand.");
        }
        String published = doc.path("issuer").asString("");
        if ( !published.replaceAll("/+$", "").equals(base) ) {
            throw invalid("The configuration belongs to another issuer: " + (published.isEmpty() ? "unknown" : published));
        }
        // Basic is the default when nothing is published
        JsonNode methods = doc.path("token_endpoint_auth_methods_supported");
        boolean post = methods.isArray() && methods.valueStream().noneMatch(m -> "client_secret_basic".equals(m.asString("")))
                && methods.valueStream().anyMatch(m -> "client_secret_post".equals(m.asString("")));
        return new Discovery(published, doc.path("authorization_endpoint").asString(""),
                doc.path("token_endpoint").asString(""), doc.path("userinfo_endpoint").asString(""),
                doc.path("jwks_uri").asString(""), post ? "client_secret_post" : "client_secret_basic");
    }

    // ---- state ----

    private synchronized void sync() {
        List<OidcProvider> rows = mapper.selectList(new QueryWrapper<OidcProvider>().orderByAsc("created_at", "provider_id"));
        if ( !rows.equals(state.rows()) ) {
            state = build(rows);
            log.info("OIDC providers in use: {}", state.active().keySet());
        }
    }

    private State build(List<OidcProvider> rows) {
        Map<String, ClientRegistration> active = new LinkedHashMap<>();
        List<OidcProviderDTO> login = new ArrayList<>();
        Map<String, String> problems = new HashMap<>();
        Map<String, OidcProvider> stored = new LinkedHashMap<>();
        rows.forEach(r -> stored.put(r.getProviderId(), r));
        if ( oidcProperties.isEnabled() ) {
            environment.forEach((id, registration) -> {
                if ( !stored.containsKey(id) ) {
                    active.put(id, registration);
                }
            });
            oidcProperties.toDtoList().stream().filter(p -> active.containsKey(p.getProvider())).forEach(login::add);
        }
        for ( OidcProvider row : rows ) {
            if ( !Boolean.TRUE.equals(row.getEnabled()) ) {
                continue;
            }
            try {
                active.put(row.getProviderId(), registration(row));
                login.add(new OidcProviderDTO(row.getProviderId(), row.getName(), row.getLogo()));
            } catch ( Exception e ) {
                log.warn("OIDC provider {} is not usable: {}", row.getProviderId(), e.getMessage());
                problems.put(row.getProviderId(), "The client secret cannot be read. Enter it again.");
            }
        }
        return new State(rows, active, List.copyOf(login), problems);
    }

    private ClientRegistration registration(OidcProvider p) throws Exception {
        return ClientRegistration.withRegistrationId(p.getProviderId())
                .clientName(p.getName())
                .clientId(p.getClientId())
                .clientSecret(p.getClientSecret().isEmpty() ? "" : EncryptAndDecryptUtils.decrypt(p.getClientSecret()))
                .clientAuthenticationMethod(new ClientAuthenticationMethod(p.getAuthMethod()))
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri(redirectUri(p.getProviderId()))
                .scope(p.getScopes().split(","))
                .issuerUri(orNull(p.getIssuer()))
                .authorizationUri(p.getAuthorizationUri())
                .tokenUri(p.getTokenUri())
                .userInfoUri(orNull(p.getUserInfoUri()))
                .jwkSetUri(orNull(p.getJwkSetUri()))
                .userNameAttributeName(orNull(p.getUserNameAttribute()))
                .build();
    }

    /** Address to register at the provider; without a server address, that of each request is used */
    private String redirectUri(String id) {
        String base = pkiProperties.getServerBaseUrl();
        return (base == null || base.isBlank() ? "{baseUrl}" : base.trim().replaceAll("/+$", ""))
                + WebSecurityConfig.OAUTH_CALLBACK_BASE_URI.replace("*", id);
    }

    /** Providers of the environment with a button; a registration alone may just be the built-in placeholder */
    private List<String> listedInEnvironment() {
        return environment.keySet().stream().filter(oidcProperties.getProviders()::containsKey).toList();
    }

    /** The client secret is encrypted like in a stored row */
    private OidcProvider fromEnvironment(String id) {
        ClientRegistration r = environment.get(id);
        OidcProperties.Provider display = oidcProperties.getProviders().get(id);
        ClientRegistration.ProviderDetails details = r.getProviderDetails();
        OidcProvider p = new OidcProvider();
        p.setProviderId(id);
        p.setName(display.getName() == null || display.getName().isBlank() ? id : display.getName());
        p.setLogo(orEmpty(display.getLogo()));
        p.setEnabled(oidcProperties.isEnabled());
        p.setClientId(r.getClientId());
        p.setClientSecret(encrypt(orEmpty(r.getClientSecret())));
        p.setScopes(r.getScopes() == null ? "" : String.join(",", r.getScopes()));
        p.setAuthMethod(r.getClientAuthenticationMethod().getValue());
        p.setIssuer(orEmpty(details.getIssuerUri()));
        p.setAuthorizationUri(details.getAuthorizationUri());
        p.setTokenUri(details.getTokenUri());
        p.setUserInfoUri(orEmpty(details.getUserInfoEndpoint().getUri()));
        p.setJwkSetUri(orEmpty(details.getJwkSetUri()));
        p.setUserNameAttribute(orEmpty(details.getUserInfoEndpoint().getUserNameAttributeName()));
        p.setGroupSync(false);
        p.setGroupClaim(DEFAULT_GROUP_CLAIM);
        p.setGroupAutoCreate(false);
        return p;
    }

    private View view(OidcProvider p, Source source, State now) {
        return new View(p.getProviderId(), source, Boolean.TRUE.equals(p.getEnabled()), p.getName(), p.getLogo(),
                p.getClientId(), !p.getClientSecret().isEmpty(), p.getScopes(), p.getAuthMethod(), p.getIssuer(),
                p.getAuthorizationUri(), p.getTokenUri(), p.getUserInfoUri(), p.getJwkSetUri(), p.getUserNameAttribute(),
                Boolean.TRUE.equals(p.getGroupSync()), p.getGroupClaim(), Boolean.TRUE.equals(p.getGroupAutoCreate()),
                redirectUri(p.getProviderId()), now.problems().get(p.getProviderId()),
                userIdentityMapper.selectCount(new QueryWrapper<UserIdentity>().eq("provider", p.getProviderId())),
                p.getUpdatedBy(), p.getUpdatedAt());
    }

    // ---- values ----

    /** Keeps the current secret, but never sends it to another server than it was entered for */
    private static String secret(Draft draft, OidcProvider row, OidcProvider current) {
        if ( draft.clientSecret() != null ) {
            return encrypt(text("client secret", draft.clientSecret(), 2000, false));
        }
        if ( current == null || current.getClientSecret().isEmpty() ) {
            return "";
        }
        if ( !URI.create(current.getTokenUri()).resolve("/").equals(URI.create(row.getTokenUri()).resolve("/")) ) {
            throw invalid("Enter the client secret again: the token endpoint is on another server.");
        }
        return current.getClientSecret();
    }

    private static String encrypt(String value) {
        if ( value.isEmpty() ) {
            return "";
        }
        try {
            return EncryptAndDecryptUtils.encrypt(value);
        } catch ( Exception e ) {
            throw new IllegalStateException("Could not encrypt the client secret", e);
        }
    }

    private static String text(String name, String value, int max, boolean required) {
        String v = value == null ? "" : value.trim();
        if ( required && v.isEmpty() ) {
            throw invalid("The " + name + " is required.");
        }
        if ( v.length() > max ) {
            throw invalid("The " + name + " is too long.");
        }
        return v;
    }

    private static String address(String name, String value, boolean required) {
        String v = text(name, value, 500, required);
        if ( v.isEmpty() ) {
            return v;
        }
        try {
            URI uri = URI.create(v);
            if ( uri.getHost() != null && uri.getFragment() == null
                    && ("https".equals(uri.getScheme()) || "http".equals(uri.getScheme())) ) {
                return v;
            }
        } catch ( IllegalArgumentException ignored ) {
            // Reported below
        }
        throw invalid("The " + name + " needs a full address starting with https://, not: " + v);
    }

    private static String logo(String value) {
        String v = value == null ? "" : value.trim();
        if ( v.length() > MAX_LOGO ) {
            throw invalid("The logo is too large.");
        }
        if ( !v.isEmpty() && !v.startsWith("https://") && !v.matches("(?s)data:image/[a-z+.-]+;base64,[A-Za-z0-9+/=\\s]+") ) {
            throw invalid("The logo must be an image or an https:// address.");
        }
        return v;
    }

    private static String orNull(String v) {
        return v == null || v.isEmpty() ? null : v;
    }

    private static String orEmpty(String v) {
        return v == null ? "" : v;
    }

    private static ParamValidateException invalid(String message) {
        return new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(), message);
    }

    private static ParamValidateException missing() {
        return new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(), "The provider does not exist.");
    }
}
