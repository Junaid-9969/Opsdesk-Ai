package com.opsdesk.notifications.dto;

import com.opsdesk.notifications.plan.NotificationType;
import jakarta.validation.constraints.NotNull;

/** The event type is part of the path; when the body repeats it, it must match. */
public record UpdateNotificationSettingRequest(NotificationType eventType, @NotNull Boolean inAppEnabled,
                                               @NotNull Boolean emailEnabled) {}
