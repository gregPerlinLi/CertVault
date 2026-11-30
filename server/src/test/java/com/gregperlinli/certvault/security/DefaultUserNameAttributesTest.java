package com.gregperlinli.certvault.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.core.AuthorizationGrantType;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * Regression test: an OIDC provider without {@code user-name-attribute} failed with
 * {@code missing_user_name_attribute}
 *
 * @author gregPerlinLi
 */
class DefaultUserNameAttributesTest {

    private static ClientRegistration.Builder registration() {
        return ClientRegistration.withRegistrationId("keycloak")
                .clientId("cert-vault")
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("http://localhost/api/v1/auth/oauth/callback/keycloak")
                .authorizationUri("https://idp.example/auth")
                .tokenUri("https://idp.example/token")
                .userInfoUri("https://idp.example/userinfo");
    }

    @Test
    void fillsMissingUserNameAttribute() {
        ClientRegistration result = DefaultUserNameAttributes.withDefault(registration().build(), "sub");
        assertEquals("sub", result.getProviderDetails().getUserInfoEndpoint().getUserNameAttributeName());
        assertEquals("keycloak", result.getRegistrationId());
    }

    @Test
    void keepsConfiguredUserNameAttribute() {
        ClientRegistration configured = registration().userNameAttributeName("preferred_username").build();
        assertSame(configured, DefaultUserNameAttributes.withDefault(configured, "sub"));
    }
}
