package com.opsdesk.notifications.ws;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class OriginPolicyTest {

    private static final String OWN = "https://desk.example.com";
    private static final List<String> ALLOWED = List.of("http://localhost:4200", "https://staging.example.com/");

    private static boolean allowed(String origin) {
        return OriginPolicy.isAllowed(origin, OWN, ALLOWED);
    }

    @Test
    void theApplicationsOwnOriginIsAllowed() {
        assertTrue(allowed("https://desk.example.com"));
        assertTrue(allowed("https://DESK.example.com"));
        assertTrue(allowed("https://desk.example.com:443"), "the default port may be written out");
        assertTrue(allowed("https://desk.example.com/"));
    }

    @Test
    void configuredOriginsAreAllowedByExactMatch() {
        assertTrue(allowed("http://localhost:4200"));
        assertTrue(allowed("https://staging.example.com"), "a trailing slash in the configuration is tolerated");
        assertFalse(allowed("http://localhost:4201"));
        assertFalse(allowed("http://localhost"));
        assertFalse(allowed("https://localhost:4200"));
    }

    @Test
    void otherSitesAreRefused() {
        assertFalse(allowed("https://evil.example.org"));
        assertFalse(allowed("https://desk.example.com.evil.org"));
        assertFalse(allowed("https://evil.desk.example.com"));
        assertFalse(allowed("http://desk.example.com"), "another scheme is another origin");
        assertFalse(allowed("https://desk.example.com:8443"));
    }

    @Test
    void thingsThatAreNotOriginsAreRefused() {
        assertFalse(allowed("null"));
        assertFalse(allowed("file://"));
        assertFalse(allowed("ftp://desk.example.com"));
        assertFalse(allowed("https://user:secret@desk.example.com"));
        assertFalse(allowed("https://desk.example.com/path"));
        assertFalse(allowed("https://desk.example.com?x=1"));
        assertFalse(allowed("desk.example.com"));
        assertFalse(allowed("*"));
    }

    @Test
    void aRequestWithoutAnOriginDoesNotComeFromABrowserPage() {
        assertTrue(allowed(null));
        assertTrue(allowed(""));
        assertTrue(allowed("   "));
    }

    @Test
    void nothingIsAllowedWhenTheOwnOriginIsUnknownAndNothingIsConfigured() {
        assertFalse(OriginPolicy.isAllowed("https://desk.example.com", null, List.of()));
    }

    @Test
    void ownOriginIsBuiltFromSchemeHostAndPort() {
        assertEquals("https://desk.example.com", OriginPolicy.originOf("https", "desk.example.com", -1));
        assertEquals("http://localhost:8080", OriginPolicy.originOf("http", "localhost", 8080));
        assertNull(OriginPolicy.originOf(null, "x", 1));
        assertTrue(OriginPolicy.isAllowed("http://localhost:8080", OriginPolicy.originOf("http", "localhost", 8080), List.of()));
    }

    @Test
    void normalizeIsPredictable() {
        assertEquals("http://localhost:4200", OriginPolicy.normalize("HTTP://LOCALHOST:4200/"));
        assertEquals("https://a.b", OriginPolicy.normalize("https://a.b:443"));
        assertEquals("http://a.b", OriginPolicy.normalize("http://a.b:80"));
        assertEquals("http://a.b:8080", OriginPolicy.normalize("http://a.b:8080"));
        assertNull(OriginPolicy.normalize(null));
        assertNull(OriginPolicy.normalize("::::"));
    }
}
