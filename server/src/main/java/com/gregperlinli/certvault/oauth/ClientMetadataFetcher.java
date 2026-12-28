package com.gregperlinli.certvault.oauth;

import com.gregperlinli.certvault.config.properties.OAuthServerProperties;
import jakarta.annotation.PreDestroy;
import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.util.Timeout;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fetches Client ID Metadata Documents: the client id is an https URL chosen by the caller, so this must not become
 * a way to reach internal services. Connections only go to public addresses (checked on the address actually
 * connected to, so DNS cannot change in between), redirects are not followed, and size and time are limited.
 *
 * @author gregPerlinLi
 * @since 2026-12-23
 */
@Component
public class ClientMetadataFetcher {

    private static final int MAX_BYTES = 16 * 1024;
    private static final long MAX_MILLIS = 8_000;
    private static final Pattern MAX_AGE = Pattern.compile("(?:^|[ ,])max-age=(\\d{1,9})");

    private final OAuthServerProperties properties;

    private final CloseableHttpClient http;

    public ClientMetadataFetcher(OAuthServerProperties properties) {
        this.properties = properties;
        DnsResolver publicOnly = new DnsResolver() {
            @Override
            public InetAddress[] resolve(String host) throws UnknownHostException {
                InetAddress[] all = InetAddress.getAllByName(host);
                for ( InetAddress a : all ) {
                    if ( !isPublic(a) ) {
                        throw new UnknownHostException(host + " is not a public address");
                    }
                }
                return all;
            }

            @Override
            public String resolveCanonicalHostname(String host) {
                return host;
            }
        };
        this.http = HttpClients.custom()
                .setConnectionManager(PoolingHttpClientConnectionManagerBuilder.create()
                        .setDnsResolver(publicOnly)
                        .setDefaultConnectionConfig(ConnectionConfig.custom()
                                .setConnectTimeout(Timeout.ofSeconds(3)).setSocketTimeout(Timeout.ofSeconds(4)).build())
                        .build())
                .setDefaultRequestConfig(RequestConfig.custom().setResponseTimeout(Timeout.ofSeconds(4))
                        .setConnectionRequestTimeout(Timeout.ofSeconds(2)).build())
                .disableRedirectHandling().disableCookieManagement().disableAutomaticRetries()
                .setUserAgent("CertVault")
                .build();
    }

    /**
     * A valid document
     *
     * @param maxAge how long it may be cached
     */
    public record Document(String clientName, String clientUri, List<String> redirectUris, Duration maxAge) {
    }

    /** Whether a client id is a metadata document URL this server accepts */
    public boolean accepts(String clientId) {
        URI u = url(clientId);
        if ( u == null || !properties.getCimd().isEnabled() ) {
            return false;
        }
        List<String> allowed = properties.getCimd().getAllowedHosts().stream()
                .map(h -> h.trim().toLowerCase(Locale.ROOT)).filter(h -> !h.isEmpty()).toList();
        String host = u.getHost().toLowerCase(Locale.ROOT);
        return allowed.isEmpty() || allowed.stream().anyMatch(h -> h.startsWith("*.")
                ? host.endsWith(h.substring(1)) : host.equals(h));
    }

    private static URI url(String clientId) {
        if ( clientId == null || clientId.length() > 500 || !clientId.startsWith("https://") ) {
            return null;
        }
        try {
            URI u = new URI(clientId);
            String path = u.getRawPath();
            boolean ok = u.getHost() != null && u.getRawUserInfo() == null && u.getRawFragment() == null
                    && (u.getPort() == -1 || u.getPort() == 443) && path != null && path.length() > 1
                    && u.normalize().equals(u);
            return ok ? u : null;
        } catch ( java.net.URISyntaxException e ) {
            return null;
        }
    }

    /**
     * Fetch and check a document
     *
     * @throws IOException when it cannot be fetched or is not valid
     */
    public Document fetch(String clientId) throws IOException {
        HttpGet get = new HttpGet(clientId);
        get.setHeader("Accept", "application/json");
        return http.execute(get, response -> {
            if ( response.getCode() != 200 || response.getEntity() == null ) {
                throw new IOException("status " + response.getCode());
            }
            byte[] body;
            try ( InputStream in = response.getEntity().getContent() ) {
                body = read(in);
            }
            var cache = response.getFirstHeader("Cache-Control");
            return parse(clientId, body, cache == null ? null : cache.getValue());
        });
    }

    private static byte[] read(InputStream in) throws IOException {
        long deadline = System.currentTimeMillis() + MAX_MILLIS;
        var out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ( (n = in.read(buf)) != -1 ) {
            out.write(buf, 0, n);
            if ( out.size() > MAX_BYTES ) {
                throw new IOException("document too large");
            }
            if ( System.currentTimeMillis() > deadline ) {
                throw new IOException("document took too long");
            }
        }
        return out.toByteArray();
    }

    static Document parse(String clientId, byte[] body, String cacheControl) throws IOException {
        JsonNode json;
        try {
            json = JsonMapper.shared().readTree(body);
        } catch ( RuntimeException e ) {
            throw new IOException("not JSON");
        }
        if ( json == null || !json.isObject() || !clientId.equals(json.path("client_id").asString("")) ) {
            throw new IOException("client_id does not match the URL");
        }
        String name = json.path("client_name").asString("");
        List<String> redirects = new ArrayList<>();
        json.path("redirect_uris").forEach(r -> redirects.add(r.asString("")));
        // A document may list addresses for other uses; only acceptable ones count
        redirects.removeIf(r -> !RedirectUris.acceptable(r));
        if ( name.isBlank() || redirects.isEmpty() ) {
            throw new IOException("client_name or usable redirect_uris missing");
        }
        if ( json.has("client_secret") ) {
            throw new IOException("a public document must not contain a client_secret");
        }
        long seconds = 3600;
        Matcher m = MAX_AGE.matcher(cacheControl == null ? "" : cacheControl.toLowerCase(Locale.ROOT));
        if ( m.find() ) {
            seconds = Math.clamp(Long.parseLong(m.group(1)), 300, 86_400);
        }
        return new Document(name, json.path("client_uri").asString(null), redirects, Duration.ofSeconds(seconds));
    }

    /** Whether an address is reachable on the public internet */
    static boolean isPublic(InetAddress a) {
        if ( a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress() || a.isSiteLocalAddress()
                || a.isMulticastAddress() ) {
            return false;
        }
        byte[] b = a.getAddress();
        int b0 = b[0] & 0xff, b1 = b[1] & 0xff, b2 = b[2] & 0xff;
        if ( a instanceof Inet4Address ) {
            return !(b0 == 0 || b0 >= 240
                    || (b0 == 100 && b1 >= 64 && b1 < 128)
                    || (b0 == 192 && b1 == 0 && (b2 == 0 || b2 == 2))
                    || (b0 == 198 && (b1 == 18 || b1 == 19))
                    || (b0 == 198 && b1 == 51 && b2 == 100)
                    || (b0 == 203 && b1 == 0 && b2 == 113));
        }
        // Global unicast only (2000::/3), without the ranges that embed IPv4 addresses (Teredo, 6to4) or documentation
        boolean teredoOrDocs = b0 == 0x20 && b1 == 0x01 && ((b2 == 0 && b[3] == 0) || (b2 == 0x0d && (b[3] & 0xff) == 0xb8));
        return (b0 & 0xe0) == 0x20 && !(b0 == 0x20 && b1 == 0x02) && !teredoOrDocs;
    }

    @PreDestroy
    void close() throws IOException {
        http.close();
    }
}
