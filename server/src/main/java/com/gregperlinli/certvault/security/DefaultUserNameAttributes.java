package com.gregperlinli.certvault.security;

import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.oidc.IdTokenClaimNames;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.util.StringUtils;

/**
 * User services that fall back to a default {@code user-name-attribute} when a provider does not configure one.
 * <p>
 * Spring Security rejects user-info responses when the attribute is missing
 * ({@code missing_user_name_attribute}). CertVault identifies external users by subject, so the
 * OIDC {@code sub} claim (or {@code id} for plain OAuth2 providers such as GitHub) is a safe default.
 *
 * @author gregPerlinLi
 * @since 2026-11-30
 */
public final class DefaultUserNameAttributes {

    static final String OAUTH2_DEFAULT = "id";

    private DefaultUserNameAttributes() {
    }

    public static OAuth2UserService<OidcUserRequest, OidcUser> oidcUserService() {
        OidcUserService delegate = new OidcUserService();
        return request -> delegate.loadUser(new OidcUserRequest(
                withDefault(request.getClientRegistration(), IdTokenClaimNames.SUB),
                request.getAccessToken(),
                request.getIdToken(),
                request.getAdditionalParameters()));
    }

    public static OAuth2UserService<OAuth2UserRequest, OAuth2User> oauth2UserService() {
        DefaultOAuth2UserService delegate = new DefaultOAuth2UserService();
        return request -> delegate.loadUser(new OAuth2UserRequest(
                withDefault(request.getClientRegistration(), OAUTH2_DEFAULT),
                request.getAccessToken(),
                request.getAdditionalParameters()));
    }

    static ClientRegistration withDefault(ClientRegistration registration, String attribute) {
        if ( StringUtils.hasText(registration.getProviderDetails().getUserInfoEndpoint().getUserNameAttributeName()) ) {
            return registration;
        }
        return ClientRegistration.withClientRegistration(registration).userNameAttributeName(attribute).build();
    }
}
