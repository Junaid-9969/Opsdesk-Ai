package com.opsdesk.common.util;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Small, well-tested text helpers shared by all modules. */
public final class Texts {

    /**
     * Control characters other than line break and tab, plus the invisible characters used to hide or reorder text:
     * zero-width space, line/paragraph separators, the bidirectional overrides, embeddings and isolates ("Trojan
     * Source"), the word joiner and the byte-order mark. The zero-width joiner and non-joiner and the left/right
     * marks are kept on purpose: emoji sequences, Persian, Indic, Arabic and Hebrew text need them.
     */
    private static final Pattern CONTROL_CHARS = Pattern.compile("[\\p{Cc}&&[^\\n\\r\\t]]|[\\u200B\\u2028\\u2029\\u202A-\\u202E\\u2060\\u2066-\\u2069\\uFEFF]");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private Texts() {}

    /** E-mail addresses are compared case-insensitively; they are stored lower-cased and trimmed. */
    public static String normalizeEmail(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * Cleans free text from a user: Unicode NFC, no control characters (line breaks and tabs are kept),
     * no invisible direction-override characters, surrounding whitespace trimmed. Returns null for null.
     */
    public static String clean(String text) {
        if (text == null) {
            return null;
        }
        String normalized = Normalizer.normalize(text, Normalizer.Form.NFC);
        return CONTROL_CHARS.matcher(normalized).replaceAll("").trim();
    }

    /** Like {@link #clean} but also collapses all whitespace (including line breaks) to single spaces. */
    public static String cleanSingleLine(String text) {
        String cleaned = clean(text);
        return cleaned == null ? null : WHITESPACE.matcher(cleaned).replaceAll(" ");
    }

    public static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }

    /** Cuts to at most {@code max} characters, ending with an ellipsis when something was removed. */
    public static String truncate(String text, int max) {
        if (text == null || text.length() <= max) {
            return text;
        }
        if (max <= 1) {
            return text.substring(0, Math.max(0, max));
        }
        int end = max - 1;
        if (Character.isHighSurrogate(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(0, end) + "…";
    }

    /** Escapes the LIKE wildcards so that user input is matched literally (use with {@code ESCAPE '\'}). */
    public static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    /** Local part of an e-mail address, e.g. "jane.doe" for "jane.doe@example.com". */
    public static String emailLocalPart(String email) {
        if (email == null) {
            return "";
        }
        int at = email.indexOf('@');
        return at > 0 ? email.substring(0, at) : email;
    }
}
