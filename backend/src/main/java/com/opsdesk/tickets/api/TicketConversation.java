package com.opsdesk.tickets.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A ticket and its comments as one viewer may see them (an employee never gets internal notes), for features that
 * reason about the whole conversation.
 */
public record TicketConversation(UUID id, String number, String title, String description,
                                 List<Message> messages) {

    /** @param internal true for an internal note, which must never be copied into text sent to the requester */
    public record Message(String authorName, boolean internal, String body, Instant createdAt) {}
}
