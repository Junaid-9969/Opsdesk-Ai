package com.opsdesk.kb.service;

import com.opsdesk.common.util.Texts;
import java.util.regex.Pattern;

/**
 * Turns the output of {@code ts_headline} into a plain-text excerpt. The query asks PostgreSQL to mark hits with the
 * characters {@link #START} and {@link #STOP}; those are removed here, together with anything that looks like an HTML tag
 * and the Markdown punctuation of the article, so that the excerpt can be shown (and escaped) as plain text and never
 * carries markup of its own.
 */
public final class ExcerptCleaner {

    /** The markers handed to {@code ts_headline} as StartSel and StopSel. */
    public static final String START = "«";
    public static final String STOP = "»";
    public static final int MAX_LENGTH = 300;

    private static final Pattern TAGS = Pattern.compile("</?[a-zA-Z!?][^>]*>?");
    private static final Pattern LINK = Pattern.compile("!?\\[([^\\]]*)]\\([^)]*\\)");
    private static final Pattern FENCE = Pattern.compile("`{3,}[a-zA-Z0-9_-]*");
    private static final Pattern LINE_PREFIX = Pattern.compile("(?m)^\\s*(#{1,6}\\s+|>+\\s*|[-*+]\\s+|\\d+[.)]\\s+)");
    private static final Pattern BACKTICKS = Pattern.compile("`+");
    /** Emphasis marks at the edge of a word; the underscore of {@code snake_case} and the star of {@code 2*3} stay. */
    private static final Pattern EMPHASIS =
            Pattern.compile("(?<![\\p{L}\\p{N}])[*_~]+|[*_~]+(?![\\p{L}\\p{N}])");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private ExcerptCleaner() {}

    public static String clean(String headline) {
        if (headline == null) {
            return null;
        }
        String text = headline.replace(START, "").replace(STOP, "");
        text = TAGS.matcher(text).replaceAll(" ");
        text = FENCE.matcher(text).replaceAll(" ");
        text = LINK.matcher(text).replaceAll("$1");
        text = LINE_PREFIX.matcher(text).replaceAll("");
        text = BACKTICKS.matcher(text).replaceAll("");
        text = EMPHASIS.matcher(text).replaceAll("");
        text = text.replace("<", " ").replace(">", " ");
        text = WHITESPACE.matcher(text).replaceAll(" ").trim();
        text = Texts.truncate(text, MAX_LENGTH);
        return text.isEmpty() ? null : text;
    }
}
