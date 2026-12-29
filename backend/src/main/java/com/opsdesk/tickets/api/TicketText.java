package com.opsdesk.tickets.api;

import java.util.UUID;

/** The text of a ticket (title and description), for features that search or reason about it. */
public record TicketText(UUID id, String title, String description) {}
