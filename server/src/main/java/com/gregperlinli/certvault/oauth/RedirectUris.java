package com.gregperlinli.certvault.oauth;

import java.net.URI;
import java.util.Collection;
import java.util.Locale;
import java.util.Set;

/**
 * Rules for client redirect URIs
 *
 * @author gregPerlinLi
 * @since 2026-12-23
 */
public final class RedirectUris {

    private static final Set<String> LOOPBACK = Set.of("127.0.0.1", "[::1]", "localhost");

    /** Editors that receive the response through their own URL scheme */
    private static final Set<String> APP_SCHEMES = Set.of("cursor", "vscode", "vscode-insiders");

    private RedirectUris() {
    }

    /**
     * Whether a client may register a redirect URI: https, http on this computer, or a known application scheme
     */
    public static boolean acceptable(String uri) {
        URI u = parse(uri);
        if ( u == null ) {
            return false;
        }
        String scheme = u.getScheme().toLowerCase(Locale.ROOT);
        if ( "https".equals(scheme) ) {
            return u.getHost() != null;
        }
        return "http".equals(scheme) ? loopback(u) : APP_SCHEMES.contains(scheme);
    }

    /**
     * Whether a requested redirect URI is registered. It must be identical, except that the port may differ on
     * loopback addresses, where applications listen on whatever port is free (RFC 8252).
     */
    public static boolean matches(Collection<String> registered, String requested) {
        URI q = parse(requested);
        if ( q == null || !acceptable(requested) ) {
            return false;
        }
        if ( registered.contains(requested) ) {
            return true;
        }
        return "http".equals(q.getScheme()) && loopback(q) && registered.stream().map(RedirectUris::parse)
                .anyMatch(r -> r != null && "http".equals(r.getScheme()) && q.getHost().equals(r.getHost())
                        && text(q.getRawPath()).equals(text(r.getRawPath()))
                        && text(q.getRawQuery()).equals(text(r.getRawQuery())));
    }

    /** Whether the response goes to a program on the user's computer */
    public static boolean local(String uri) {
        URI u = parse(uri);
        return u != null && "http".equals(u.getScheme()) && loopback(u);
    }

    private static boolean loopback(URI u) {
        return u.getHost() != null && LOOPBACK.contains(u.getHost());
    }

    private static URI parse(String uri) {
        if ( uri == null || uri.isBlank() || uri.length() > 1000 ) {
            return null;
        }
        try {
            URI u = new URI(uri);
            return u.getScheme() == null || u.isOpaque() || u.getRawFragment() != null || u.getRawUserInfo() != null ? null : u;
        } catch ( java.net.URISyntaxException e ) {
            return null;
        }
    }

    private static String text(String s) {
        return s == null ? "" : s;
    }
}
