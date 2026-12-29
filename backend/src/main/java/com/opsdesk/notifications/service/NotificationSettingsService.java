package com.opsdesk.notifications.service;

import com.opsdesk.audit.AuditAction;
import com.opsdesk.audit.AuditEntityType;
import com.opsdesk.audit.AuditService;
import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.jdbc.Jdbc;
import com.opsdesk.notifications.dto.NotificationSettingDto;
import com.opsdesk.notifications.dto.UpdateNotificationSettingRequest;
import com.opsdesk.notifications.plan.NotificationType;
import java.time.Clock;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Which channels are switched on for each kind of notification. A kind without a row counts as in-app on, e-mail off. */
@Service
public class NotificationSettingsService {

    private final JdbcClient jdbc;
    private final AuditService audit;
    private final Clock clock;

    public NotificationSettingsService(JdbcClient jdbc, AuditService audit, Clock clock) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Map<NotificationType, NotificationSettingDto> byType() {
        Map<NotificationType, NotificationSettingDto> map = new EnumMap<>(NotificationType.class);
        for (NotificationType type : NotificationType.values()) {
            map.put(type, new NotificationSettingDto(type, true, false));
        }
        jdbc.sql("SELECT event_type, in_app_enabled, email_enabled FROM notification_settings")
                .query((rs, n) -> new Object[] {rs.getString("event_type"), rs.getBoolean("in_app_enabled"), rs.getBoolean("email_enabled")})
                .list()
                .forEach(row -> {
                    try {
                        NotificationType type = NotificationType.valueOf((String) row[0]);
                        map.put(type, new NotificationSettingDto(type, (Boolean) row[1], (Boolean) row[2]));
                    } catch (IllegalArgumentException ignored) {
                        // a row for a kind this version does not know: leave it alone
                    }
                });
        return map;
    }

    @Transactional(readOnly = true)
    public List<NotificationSettingDto> all() {
        return List.copyOf(byType().values());
    }

    @Transactional
    public NotificationSettingDto update(String eventType, UpdateNotificationSettingRequest request) {
        NotificationType type;
        try {
            type = NotificationType.valueOf(eventType == null ? "" : eventType.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw ApiException.notFound("Notification type");
        }
        if (request.eventType() != null && request.eventType() != type) {
            throw ApiException.validation("eventType", "The event type in the body must match the one in the path.");
        }
        NotificationSettingDto before = byType().get(type);
        jdbc.sql("""
                        INSERT INTO notification_settings (event_type, in_app_enabled, email_enabled, updated_at)
                        VALUES (:type, :inApp, :email, :now)
                        ON CONFLICT (event_type) DO UPDATE
                           SET in_app_enabled = EXCLUDED.in_app_enabled, email_enabled = EXCLUDED.email_enabled,
                               updated_at = EXCLUDED.updated_at
                        """)
                .param("type", type.name())
                .param("inApp", request.inAppEnabled())
                .param("email", request.emailEnabled())
                .param("now", Jdbc.ts(clock.instant()))
                .update();
        NotificationSettingDto after = new NotificationSettingDto(type, request.inAppEnabled(), request.emailEnabled());
        if (!after.equals(before)) {
            Map<String, String> details = new LinkedHashMap<>();
            details.put("inApp", before.inAppEnabled() + " -> " + after.inAppEnabled());
            details.put("email", before.emailEnabled() + " -> " + after.emailEnabled());
            audit.record(AuditAction.NOTIFICATION_SETTINGS_CHANGED, AuditEntityType.NOTIFICATION_SETTING, type.name(),
                    "Notification settings for " + type.name() + " changed", details);
        }
        return after;
    }
}
