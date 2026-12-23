package com.gregperlinli.certvault.controller;

import com.gregperlinli.certvault.config.properties.OAuthServerProperties;
import com.gregperlinli.certvault.domain.entities.OAuthClient;
import com.gregperlinli.certvault.oauth.OAuthClients;
import com.gregperlinli.certvault.oauth.OAuthRegistration;
import com.gregperlinli.certvault.oauth.OAuthResources;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * OAuth endpoints next to those of the authorization server: protected resource metadata (RFC 9728) and dynamic
 * client registration (RFC 7591). Their format is given by the standards, not by this API's result envelope.
 *
 * @author gregPerlinLi
 * @since 2026-12-23
 */
@Hidden
@RestController
public class OAuthProtocolController {

    @Resource
    OAuthServerProperties properties;

    @Resource
    OAuthResources resources;

    @Resource
    OAuthClients clients;

    @Resource
    OAuthRegistration registration;

    @GetMapping(value = {"/.well-known/oauth-protected-resource", "/.well-known/oauth-protected-resource/mcp"})
    public ResponseEntity<Map<String, Object>> mcpResource() {
        return resources.mcpAvailable() ? resource(resources.mcp(), "CertVault MCP", false) : ResponseEntity.notFound().build();
    }

    @GetMapping(value = "/.well-known/oauth-protected-resource/api")
    public ResponseEntity<Map<String, Object>> apiResource() {
        return properties.isEnabled() ? resource(resources.api(), "CertVault API", true) : ResponseEntity.notFound().build();
    }

    private ResponseEntity<Map<String, Object>> resource(String uri, String name, boolean official) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("resource", uri);
        m.put("resource_name", name);
        m.put("authorization_servers", List.of(resources.issuer()));
        m.put("scopes_supported", List.copyOf(OAuthResources.scopes(official)));
        m.put("bearer_methods_supported", List.of("header"));
        return ResponseEntity.ok(m);
    }

    @PostMapping(value = "/oauth/register")
    public ResponseEntity<Map<String, Object>> register(HttpServletRequest request) throws IOException {
        if ( !properties.isEnabled() || !properties.getDcr().isEnabled() ) {
            return ResponseEntity.notFound().build();
        }
        OAuthRegistration.Request r;
        try {
            r = registration.read(request);
        } catch ( OAuthRegistration.Rejected e ) {
            return ResponseEntity.status(e.status()).body(Map.of("error", e.code(), "error_description", e.getMessage()));
        }
        OAuthClient c = clients.register(r.name(), r.uri(), r.redirectUris());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("client_id", c.getClientId());
        m.put("client_id_issued_at", c.getCreatedAt().atZone(ZoneId.systemDefault()).toEpochSecond());
        m.put("client_name", c.getClientName());
        m.put("redirect_uris", r.redirectUris());
        m.put("grant_types", List.of("authorization_code", "refresh_token"));
        m.put("response_types", List.of("code"));
        m.put("token_endpoint_auth_method", "none");
        m.put("scope", String.join(" ", OAuthResources.scopes(false)));
        return ResponseEntity.status(201).cacheControl(CacheControl.noStore()).body(m);
    }
}
