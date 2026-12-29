package com.opsdesk.common.util;

import java.util.LinkedHashMap;
import java.util.Map;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads and writes the small "flat JSON object of strings" stored in the {@code details} columns of
 * ticket_events and audit_events, e.g. {@code {"from":"NEW","to":"TRIAGED"}}. Values are always strings so
 * the API can return them as {@code Record<string, string>}.
 */
public final class FlatJson {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private static final TypeReference<LinkedHashMap<String, String>> STRING_MAP = new TypeReference<>() {};

    private FlatJson() {}

    public static String write(Map<String, String> details) {
        if (details == null || details.isEmpty()) {
            return "{}";
        }
        Map<String, String> clean = new LinkedHashMap<>();
        details.forEach((key, value) -> {
            if (key != null && value != null) {
                clean.put(key, Texts.truncate(value, 300));
            }
        });
        return MAPPER.writeValueAsString(clean);
    }

    public static Map<String, String> read(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return MAPPER.readValue(json, STRING_MAP);
        } catch (RuntimeException ex) {
            // A malformed details column must never break a list endpoint.
            return Map.of();
        }
    }
}
