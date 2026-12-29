package com.opsdesk.common.util;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Builds PostgreSQL {@code tsquery} text from raw user input, so that a search box can never inject
 * tsquery operators. Only letters and digits survive; everything else separates words.
 *
 * <p>Use the result with {@code to_tsquery('english', :q)} and the {@code search_vector} columns:
 * <pre>
 *   WHERE t.search_vector @@ to_tsquery('english', :q)
 * </pre>
 *
 * <p>"Wi-Fi" is found even in text that spells it "wifi": a hyphenated word becomes
 * {@code ((wi:* & fi:*) | wifi:*)}.
 */
public final class FullText {

    private static final Pattern WORD = Pattern.compile("\\S+");
    private static final Pattern TOKEN = Pattern.compile("[\\p{L}\\p{N}]+");
    private static final int MAX_WORDS = 8;
    private static final int MAX_TOKEN_LENGTH = 40;

    private FullText() {}

    /**
     * Every word must match, each as a prefix ("print" matches "printer"). For interactive search boxes.
     * Empty when the input has no usable words.
     */
    public static Optional<String> prefixAnd(String input) {
        List<String> groups = new ArrayList<>();
        for (List<String> tokens : words(input)) {
            groups.add(group(tokens));
        }
        return groups.isEmpty() ? Optional.empty() : Optional.of(String.join(" & ", groups));
    }

    /**
     * Any word may match; combine with {@code ts_rank} to order by relevance. For recommendations, where the
     * input is a whole ticket description. Uses at most {@code maxTerms} distinct tokens (longest first).
     */
    public static Optional<String> anyOf(String input, int maxTerms) {
        Set<String> distinct = new LinkedHashSet<>();
        for (List<String> tokens : words(input)) {
            distinct.addAll(tokens);
        }
        List<String> terms = distinct.stream()
                .filter(token -> token.length() >= 3)
                .sorted((a, b) -> Integer.compare(b.length(), a.length()))
                .limit(Math.max(1, maxTerms))
                .toList();
        if (terms.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(String.join(" | ", terms));
    }

    /** The lower-cased alphanumeric tokens of the input, in order, without duplicates. */
    public static List<String> tokens(String input) {
        Set<String> distinct = new LinkedHashSet<>();
        for (List<String> tokens : words(input)) {
            distinct.addAll(tokens);
        }
        return List.copyOf(distinct);
    }

    private static List<List<String>> words(String input) {
        List<List<String>> result = new ArrayList<>();
        if (input == null) {
            return result;
        }
        Matcher word = WORD.matcher(input.toLowerCase(Locale.ROOT));
        while (word.find() && result.size() < MAX_WORDS) {
            List<String> tokens = new ArrayList<>();
            Matcher token = TOKEN.matcher(word.group());
            while (token.find()) {
                String value = token.group();
                tokens.add(value.length() > MAX_TOKEN_LENGTH ? value.substring(0, MAX_TOKEN_LENGTH) : value);
            }
            if (!tokens.isEmpty()) {
                result.add(tokens);
            }
        }
        return result;
    }

    private static String group(List<String> tokens) {
        if (tokens.size() == 1) {
            return tokens.get(0) + ":*";
        }
        String all = tokens.stream().map(token -> token + ":*").reduce((a, b) -> a + " & " + b).orElseThrow();
        String joined = String.join("", tokens);
        // The outer parentheses matter: in tsquery "&" binds tighter than "|", so the group must stay one operand.
        return "((" + all + ") | " + joined + ":*)";
    }
}
