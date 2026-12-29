package com.opsdesk.common.util;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.time.Instant;
import java.util.Collection;
import java.util.stream.Collectors;

/**
 * Writes CSV that is safe to open in a spreadsheet (RFC 4180 quoting, CRLF line ends).
 *
 * <p><b>Formula injection:</b> a text cell that starts with {@code = + - @ TAB CR} is evaluated as a formula by
 * Excel, LibreOffice and Google Sheets. Such cells are prefixed with a single quote so that they are shown as text.
 * Numbers must be passed as {@link Number}, not as text: only text is neutralised, so a negative number stays a
 * number. Everything a user typed (titles, names, e-mail addresses, summaries) is text and is neutralised.
 */
public final class CsvWriter {

    private static final String LINE_END = "\r\n";

    private final Writer out;

    public CsvWriter(Writer out) {
        this.out = out;
    }

    /** Writes one record. {@code null} becomes an empty cell, an {@link Instant} its ISO-8601 form. */
    public void writeRow(Object... cells) {
        try {
            out.write(row(cells));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The CSV record for the cells, including the line end. */
    public static String row(Object... cells) {
        StringBuilder line = new StringBuilder();
        for (int i = 0; i < cells.length; i++) {
            if (i > 0) {
                line.append(',');
            }
            line.append(cell(cells[i]));
        }
        return line.append(LINE_END).toString();
    }

    /** One cell, quoted when it contains a comma, quote or line break, and neutralised when it could be a formula. */
    public static String cell(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof Number || value instanceof Boolean) {
            return value.toString();
        }
        String text = value instanceof Instant instant ? instant.toString()
                : value instanceof Collection<?> items
                        ? items.stream().map(String::valueOf).collect(Collectors.joining("; "))
                        : value.toString();
        if (startsLikeFormula(text)) {
            text = "'" + text;
        }
        if (needsQuotes(text)) {
            return '"' + text.replace("\"", "\"\"") + '"';
        }
        return text;
    }

    private static boolean startsLikeFormula(String text) {
        if (text.isEmpty()) {
            return false;
        }
        char first = text.charAt(0);
        return first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r';
    }

    private static boolean needsQuotes(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == ',' || c == '"' || c == '\n' || c == '\r') {
                return true;
            }
        }
        return false;
    }
}
