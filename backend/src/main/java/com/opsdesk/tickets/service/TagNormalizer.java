package com.opsdesk.tickets.service;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.limits.Limits;
import com.opsdesk.common.util.Texts;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Turns the tags a person typed into the canonical form that is stored and searched: lower case, words joined by
 * {@code -}, no leading {@code #}, only letters, digits, {@code .}, {@code _} and {@code -}, 2 to 30 characters,
 * no duplicates, at most {@link Limits#TAGS_MAX_COUNT}. Blank entries are ignored; anything else that does not fit is
 * rejected with a message on the field {@code tags} instead of being silently altered into something unexpected.
 */
public final class TagNormalizer {

    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final Pattern ALLOWED = Pattern.compile("[\\p{L}\\p{N}][\\p{L}\\p{N}._-]*");

    private TagNormalizer() {}

    /** The canonical tags in the order given; an empty list for null. */
    public static List<String> normalize(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        Set<String> tags = new LinkedHashSet<>();
        for (String candidate : raw) {
            String tag = normalizeOne(candidate);
            if (tag != null) {
                tags.add(tag);
            }
        }
        if (tags.size() > Limits.TAGS_MAX_COUNT) {
            throw ApiException.validation("tags", "Use at most " + Limits.TAGS_MAX_COUNT + " tags.");
        }
        return List.copyOf(tags);
    }

    /** One tag in canonical form, or null when the entry is blank. */
    static String normalizeOne(String candidate) {
        String text = Texts.cleanSingleLine(candidate);
        if (text == null) {
            return null;
        }
        int start = 0;
        while (start < text.length() && text.charAt(start) == '#') {
            start++;
        }
        text = WHITESPACE.matcher(text.substring(start).trim().toLowerCase(Locale.ROOT)).replaceAll("-");
        if (text.isEmpty()) {
            return null;
        }
        if (text.length() < Limits.TAG_MIN_LENGTH || text.length() > Limits.TAG_MAX_LENGTH) {
            throw ApiException.validation("tags", "A tag must be between " + Limits.TAG_MIN_LENGTH + " and "
                    + Limits.TAG_MAX_LENGTH + " characters: \"" + Texts.truncate(text, 40) + "\".");
        }
        if (!ALLOWED.matcher(text).matches()) {
            throw ApiException.validation("tags",
                    "A tag may only contain letters, digits, '.', '_' and '-': \"" + Texts.truncate(text, 40) + "\".");
        }
        return text;
    }
}
