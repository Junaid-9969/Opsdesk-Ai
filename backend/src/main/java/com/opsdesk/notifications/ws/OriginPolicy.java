package com.opsdesk.notifications.ws;

import java.net.URI;
import java.util.List;
import java.util.Locale;

/**
 * Which {@code Origin} a browser may open the WebSocket from: the application's own origin, or one of the exact origins
 * configured in {@code opsdesk.security.cors-allowed-origins}. Requests without an {@code Origin} header do not come from a
 * browser page (a page always sends it), so they are not subject to cross-site abuse and are let through to authentication.
 */
public final class OriginPolicy {

    private OriginPolicy() {}

    public static boolean isAllowed(String origin, String ownOrigin, List<String> allowedOrigins) {
        if (origin == null || origin.isBlank()) {
            return true;
        }
        String candidate = normalize(origin);
        if (candidate == null) {
            return false; // "null" (sandboxed pages, file://) or something that is not an origin
        }
        if (candidate.equals(normalize(ownOrigin))) {
            return true;
        }
        for (String allowed : allowedOrigins) {
            if (candidate.equals(normalize(allowed))) {
                return true;
            }
        }
        return false;
    }

    /** {@code scheme://host[:port]}, as the browser would send it, for the server's own address. */
    public static String originOf(String scheme, String host, int port) {
        if (scheme == null || host == null) {
            return null;
        }
        return scheme + "://" + host + (port > 0 ? ":" + port : "");
    }

    /** Lower-cases, drops the default port and a trailing slash; null when the text is not a plain http(s) origin. */
    static String normalize(String origin) {
        if (origin == null) {
            return null;
        }
        try {
            URI uri = new URI(origin.trim());
            String scheme = uri.getScheme() == null ? null : uri.getScheme().toLowerCase(Locale.ROOT);
            String host = uri.getHost() == null ? null : uri.getHost().toLowerCase(Locale.ROOT);
            if (scheme == null || host == null || !(scheme.equals("http") || scheme.equals("https"))) {
                return null;
            }
            if (uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null
                    || (uri.getPath() != null && !uri.getPath().isEmpty() && !uri.getPath().equals("/"))) {
                return null;
            }
            int port = uri.getPort();
            boolean defaultPort = port == -1 || (scheme.equals("http") && port == 80) || (scheme.equals("https") && port == 443);
            return scheme + "://" + host + (defaultPort ? "" : ":" + port);
        } catch (java.net.URISyntaxException ex) {
            return null;
        }
    }
}
