package com.opsdesk.notifications.plan;

import java.util.Set;
import java.util.UUID;

/** A content-free "something changed on this ticket" signal for open browser tabs. */
public record LiveUpdate(UUID ticketId, String ticketNumber, Change change, Set<UUID> recipients) {

    /** The names are part of the WebSocket contract ({@code WsMessage} in api.models.ts). */
    public enum Change { CREATED, STATUS, ASSIGNMENT, COMMENT, FIELDS, SLA, ATTACHMENT }

    public LiveUpdate {
        recipients = Set.copyOf(recipients);
    }
}
