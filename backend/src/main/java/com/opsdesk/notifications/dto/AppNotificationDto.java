package com.opsdesk.notifications.dto;

import com.opsdesk.notifications.plan.NotificationType;
import java.time.Instant;
import java.util.UUID;

/** {@code AppNotification} in api.models.ts. */
public record AppNotificationDto(UUID id, NotificationType type, String title, String body, UUID ticketId,
                                 String ticketNumber, boolean read, Instant createdAt) {}
