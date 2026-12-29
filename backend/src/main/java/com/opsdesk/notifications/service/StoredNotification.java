package com.opsdesk.notifications.service;

import com.opsdesk.notifications.dto.AppNotificationDto;
import com.opsdesk.notifications.plan.NotificationType;
import java.time.Instant;
import java.util.UUID;

/** A notification row that was really inserted (not a duplicate), with what delivery needs. */
public record StoredNotification(UUID id, UUID userId, NotificationType type, String title, String body, UUID ticketId,
                                 String ticketNumber, Instant createdAt, boolean emailWanted) {

    public AppNotificationDto toDto() {
        return new AppNotificationDto(id, type, title, body, ticketId, ticketNumber, false, createdAt);
    }
}
