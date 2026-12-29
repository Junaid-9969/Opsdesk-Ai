package com.opsdesk.notifications.mail;

import java.util.UUID;

/** Builds the plain-text e-mail for one notification. Pure: no mail API, no I/O. */
public final class MailComposer {

    private MailComposer() {}

    public record Message(String from, String to, String subject, String text) {}

    public static Message compose(String from, String to, String title, String body, UUID ticketId, String baseUrl) {
        String subject = "[OpsDesk] " + oneLine(title);
        StringBuilder text = new StringBuilder();
        text.append(oneLine(body)).append("\n\n");
        if (ticketId != null && baseUrl != null && !baseUrl.isBlank()) {
            text.append("Open the ticket: ").append(stripTrailingSlash(baseUrl.trim())).append("/tickets/").append(ticketId).append("\n\n");
        }
        text.append("--\nYou receive this message because of the notification settings in OpsDesk AI.\n");
        return new Message(from, to, subject, text.toString());
    }

    /** Line breaks in a header value would allow header injection; collapse them. */
    static String oneLine(String text) {
        return text == null ? "" : text.replaceAll("[\\r\\n\\u2028\\u2029]+", " ").trim();
    }

    private static String stripTrailingSlash(String url) {
        String result = url;
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }
}
