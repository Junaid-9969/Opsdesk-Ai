package com.opsdesk.kb.service;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.limits.Limits;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Tags are lower case, use "-" instead of spaces and separators ({@code / \ , ; : |}) and contain only letters, digits
 * and {@code . _ + # -}; dashes and dots at either end are dropped.
 */
public final class TagNormalizer {

    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final Pattern SEPARATORS = Pattern.compile("[/\\\\,;:|]");
    private static final Pattern FORBIDDEN = Pattern.compile("[^\\p{L}\\p{N}._+#-]");
    private static final Pattern DASHES = Pattern.compile("-{2,}");
    private static final Pattern EDGES = Pattern.compile("^[-.]+|[-.]+$");

    private TagNormalizer() {}

    /** Blank entries are ignored, duplicates are merged; an entry that is too short or too long, or too many tags, is an error. */
    public static List<String> normalize(List<String> raw) {
        Set<String> tags = new LinkedHashSet<>();
        if (raw != null) {
            for (String entry : raw) {
                if (entry == null || entry.isBlank()) {
                    continue;
                }
                String tag = one(entry);
                if (tag.length() < Limits.TAG_MIN_LENGTH || tag.length() > Limits.TAG_MAX_LENGTH) {
                    throw ApiException.validation("tags", "Each tag must have between " + Limits.TAG_MIN_LENGTH + " and "
                            + Limits.TAG_MAX_LENGTH + " letters or digits (\"" + shorten(entry) + "\").");
                }
                tags.add(tag);
            }
        }
        if (tags.size() > Limits.TAGS_MAX_COUNT) {
            throw ApiException.validation("tags", "Use at most " + Limits.TAGS_MAX_COUNT + " tags.");
        }
        return new ArrayList<>(tags);
    }

    static String one(String entry) {
        String tag = WHITESPACE.matcher(entry.trim().toLowerCase(Locale.ROOT)).replaceAll("-");
        tag = SEPARATORS.matcher(tag).replaceAll("-");
        tag = FORBIDDEN.matcher(tag).replaceAll("");
        tag = DASHES.matcher(tag).replaceAll("-");
        return EDGES.matcher(tag).replaceAll("");
    }

    private static String shorten(String text) {
        String single = text.replaceAll("\\s+", " ").trim();
        return single.length() <= 40 ? single : single.substring(0, 39) + "…";
    }
}
