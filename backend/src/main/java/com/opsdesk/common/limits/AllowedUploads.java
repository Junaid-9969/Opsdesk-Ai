package com.opsdesk.common.limits;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * The attachment allow-list: extension -> the media type the server uses when it serves the file back. Everything else
 * is rejected. Deliberately absent: SVG and HTML (can carry script), archives, executables, scripts and Office files with
 * macros. The attachments module additionally checks that the file content matches its extension (magic numbers).
 */
public final class AllowedUploads {

    private static final Map<String, String> MEDIA_TYPES = Map.ofEntries(
            Map.entry("png", "image/png"),
            Map.entry("jpg", "image/jpeg"),
            Map.entry("jpeg", "image/jpeg"),
            Map.entry("gif", "image/gif"),
            Map.entry("webp", "image/webp"),
            Map.entry("pdf", "application/pdf"),
            Map.entry("txt", "text/plain"),
            Map.entry("log", "text/plain"),
            Map.entry("csv", "text/csv"),
            Map.entry("md", "text/plain"),
            Map.entry("json", "application/json"),
            Map.entry("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
            Map.entry("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
            Map.entry("pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation"));

    private AllowedUploads() {}

    /** The allowed extensions, lower-case, without dot, sorted. */
    public static List<String> extensions() {
        return MEDIA_TYPES.keySet().stream().sorted().toList();
    }

    /** The media type for an extension (case-insensitive), empty when the extension is not allowed. */
    public static Optional<String> mediaTypeFor(String extension) {
        if (extension == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(MEDIA_TYPES.get(extension.toLowerCase(Locale.ROOT)));
    }
}
