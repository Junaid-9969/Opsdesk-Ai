package com.opsdesk.notifications.plan;

import com.opsdesk.common.util.Texts;
import com.opsdesk.tickets.domain.Priority;
import com.opsdesk.tickets.domain.TicketStatus;
import com.opsdesk.tickets.domain.TicketType;
import com.opsdesk.tickets.event.TicketSlaEvent;
import java.util.Locale;

/** Wording of notifications: one line, bounded length, and only facts a recipient may see (never comment text). */
final class NotificationText {

    static final int MAX_TITLE = 200;
    static final int MAX_BODY = 500;

    private NotificationText() {}

    /** Collapses every run of white space (including line breaks) and cuts to {@code max} characters. */
    static String line(String text, int max) {
        String single = Texts.cleanSingleLine(text);
        return single == null ? "" : Texts.truncate(single, max);
    }

    static String title(String text) {
        return line(text, MAX_TITLE);
    }

    static String body(String text) {
        return line(text, MAX_BODY);
    }

    static String status(TicketStatus status) {
        return switch (status) {
            case NEW -> "New";
            case TRIAGED -> "Triaged";
            case IN_PROGRESS -> "In progress";
            case WAITING_FOR_USER -> "Waiting for you";
            case RESOLVED -> "Resolved";
            case CLOSED -> "Closed";
            case REOPENED -> "Reopened";
        };
    }

    static String priority(Priority priority) {
        return priority.name().charAt(0) + priority.name().substring(1).toLowerCase(Locale.ROOT);
    }

    static String type(TicketType type) {
        return type.name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    static String clock(TicketSlaEvent.Clock clock) {
        return clock == TicketSlaEvent.Clock.FIRST_RESPONSE ? "first response" : "resolution";
    }
}
