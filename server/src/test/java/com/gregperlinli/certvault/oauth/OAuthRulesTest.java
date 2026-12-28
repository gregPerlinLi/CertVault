package com.gregperlinli.certvault.oauth;

import com.gregperlinli.certvault.config.properties.McpProperties;
import com.gregperlinli.certvault.config.properties.OAuthServerProperties;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Redirect URIs, resources, metadata documents and the addresses they may be fetched from
 *
 * @author gregPerlinLi
 */
class OAuthRulesTest {

    @Test
    void redirectUris() {
        for ( String ok : List.of("https://app.example/cb", "http://127.0.0.1:1234/cb", "http://localhost/cb",
                "http://[::1]:9/cb", "cursor://anysphere.cursor-mcp/oauth/callback") ) {
            assertTrue(RedirectUris.acceptable(ok), ok);
        }
        for ( String bad : List.of("http://app.example/cb", "javascript:alert(1)", "data:text/html,x", "https://a/cb#f",
                "https://user@a.example/cb", "http://127.0.0.1.evil.example/cb", "file:///etc/passwd", "") ) {
            assertFalse(RedirectUris.acceptable(bad), bad);
        }
        List<String> registered = List.of("http://127.0.0.1/callback", "https://app.example/cb");
        assertTrue(RedirectUris.matches(registered, "http://127.0.0.1:53122/callback"), "any port on loopback");
        assertFalse(RedirectUris.matches(registered, "http://127.0.0.1:53122/other"));
        assertFalse(RedirectUris.matches(registered, "http://localhost:53122/callback"), "another host");
        assertFalse(RedirectUris.matches(registered, "http://127.0.0.1:53122/callback?x=1"));
        assertTrue(RedirectUris.matches(registered, "https://app.example/cb"));
        assertFalse(RedirectUris.matches(registered, "https://app.example:8443/cb"), "ports count elsewhere");
        assertFalse(RedirectUris.matches(registered, "https://app.example/cb/"));
    }

    @Test
    void onlyPublicAddressesAreFetched() throws Exception {
        for ( String internal : List.of("127.0.0.1", "10.1.2.3", "172.16.0.1", "192.168.1.1", "169.254.169.254", "0.0.0.0",
                "100.64.0.1", "198.18.0.1", "224.0.0.1", "255.255.255.255", "::1", "fe80::1", "fd00::1", "::ffff:10.0.0.1",
                "64:ff9b::a00:1", "2002:a00:1::", "2001:db8::1", "2001::1") ) {
            assertFalse(ClientMetadataFetcher.isPublic(InetAddress.getByName(internal)), internal);
        }
        for ( String open : List.of("1.1.1.1", "8.8.8.8", "2606:4700::1111", "2001:4860:4860::8888") ) {
            assertTrue(ClientMetadataFetcher.isPublic(InetAddress.getByName(open)), open);
        }
        ClientMetadataFetcher f = new ClientMetadataFetcher(new OAuthServerProperties());
        assertThrows(IOException.class, () -> f.fetch("https://localhost/client.json"));
        assertThrows(IOException.class, () -> f.fetch("https://127.0.0.1/client.json"));
    }

    @Test
    void acceptedClientIds() {
        OAuthServerProperties p = new OAuthServerProperties();
        ClientMetadataFetcher f = new ClientMetadataFetcher(p);
        assertTrue(f.accepts("https://opencode.ai/oauth/opencode/client.json"));
        for ( String bad : List.of("http://a.example/c.json", "https://a.example", "https://a.example/", "https://u@a.example/c",
                "https://a.example:8443/c", "https://a.example/x/../c", "https://a.example/c#x", "opencode") ) {
            assertFalse(f.accepts(bad), bad);
        }
        p.getCimd().setAllowedHosts(List.of("opencode.ai", "*.example.com"));
        assertTrue(f.accepts("https://opencode.ai/c.json"));
        assertTrue(f.accepts("https://a.example.com/c.json"));
        assertFalse(f.accepts("https://example.com/c.json"));
        assertFalse(f.accepts("https://evilopencode.ai/c.json"));
        p.getCimd().setEnabled(false);
        assertFalse(f.accepts("https://opencode.ai/c.json"));
    }

    @Test
    void metadataDocuments() throws Exception {
        String id = "https://app.example/client.json";
        var doc = parse(id, "{\"client_id\":\"" + id + "\",\"client_name\":\"App\",\"redirect_uris\":"
                + "[\"http://127.0.0.1/cb\",\"http://evil.example/cb\"]}", "public, max-age=7200");
        assertEquals(List.of("http://127.0.0.1/cb"), doc.redirectUris());
        assertEquals(Duration.ofHours(2), doc.maxAge());
        assertThrows(IOException.class, () -> parse(id, "{\"client_id\":\"https://other.example/c\",\"client_name\":\"A\",\"redirect_uris\":[\"https://a/cb\"]}", null));
        assertThrows(IOException.class, () -> parse(id, "{\"client_id\":\"" + id + "\",\"client_name\":\"A\"}", null));
        assertThrows(IOException.class, () -> parse(id, "<html>", null));
        assertEquals("AppName", OAuthClients.displayName("App\u202e\u0000Name"));
        assertEquals("Unnamed application", OAuthClients.displayName(" \n"));
    }

    private static ClientMetadataFetcher.Document parse(String id, String json, String cache) throws IOException {
        return ClientMetadataFetcher.parse(id, json.getBytes(StandardCharsets.UTF_8), cache);
    }

    @Test
    void resourcesAndIssuer() {
        OAuthServerProperties p = new OAuthServerProperties();
        p.setEnabled(true);
        for ( String bad : List.of("", "http://cv.example", "https://cv.example/base", "cv.example") ) {
            p.setIssuer(bad);
            assertThrows(IllegalStateException.class, () -> ReflectionTestUtils.invokeMethod(p, "validate"), bad);
        }
        p.setIssuer("https://cv.example/");
        ReflectionTestUtils.invokeMethod(p, "validate");
        McpProperties mcp = new McpProperties();
        mcp.setEnabled(true);
        OAuthResources r = new OAuthResources(p, mcp);
        assertEquals("https://cv.example/mcp", r.resolve("app", null));
        assertEquals("https://cv.example/mcp", r.resolve("app", "HTTPS://CV.example/mcp/"));
        assertNull(r.resolve("app", "https://cv.example/api"), "only the CLI may use the REST API");
        assertNull(r.resolve("app", "https://other.example/mcp"));
        assertEquals("https://cv.example/api", r.resolve(OAuthResources.CLI_CLIENT_ID, null));
        assertNull(r.resolve(OAuthResources.CLI_CLIENT_ID, "https://cv.example/mcp"));
        mcp.setEnabled(false);
        assertNull(r.resolve("app", null));
        assertFalse(OAuthResources.scopes(false).contains("ca:manage"));
        assertFalse(OAuthResources.scopes(true).contains("ca:privkey"));
        assertTrue(OAuthResources.scopes(true).contains("ca:manage"));
    }
}
