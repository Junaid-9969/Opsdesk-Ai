package com.opsdesk.notifications.dto;

import com.opsdesk.notifications.plan.NotificationType;

/** {@code NotificationSetting} in api.models.ts: which channels are on for one kind of notification. */
public record NotificationSettingDto(NotificationType eventType, boolean inAppEnabled, boolean emailEnabled) {}
