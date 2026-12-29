package com.opsdesk.notifications.plan;

import java.util.UUID;

/**
 * One notification that should exist after an event. {@code dedupeKey} is stable for the same cause, so processing an
 * event twice creates one row (the table has a unique constraint on user and key).
 */
public record PlannedNotification(UUID userId, NotificationType type, String title, String body, String dedupeKey) {}
