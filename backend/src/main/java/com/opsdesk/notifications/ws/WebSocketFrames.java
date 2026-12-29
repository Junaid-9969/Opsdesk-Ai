package com.opsdesk.notifications.ws;

import com.opsdesk.notifications.dto.AppNotificationDto;
import com.opsdesk.notifications.plan.LiveUpdate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import tools.jackson.databind.json.JsonMapper;

/** The JSON frames the server sends; the shapes are {@code WsMessage} in api.models.ts. No ticket content is ever included. */
public final class WebSocketFrames {

    private WebSocketFrames() {}

    public static String connected(JsonMapper json, UUID userId) {
        Map<String, Object> frame = new LinkedHashMap<>();
        frame.put("type", "connected");
        frame.put("userId", userId);
        return json.writeValueAsString(frame);
    }

    public static String notification(JsonMapper json, AppNotificationDto notification, long unreadCount) {
        Map<String, Object> frame = new LinkedHashMap<>();
        frame.put("type", "notification");
        frame.put("notification", notification);
        frame.put("unreadCount", unreadCount);
        return json.writeValueAsString(frame);
    }

    public static String ticketUpdated(JsonMapper json, LiveUpdate update) {
        Map<String, Object> frame = new LinkedHashMap<>();
        frame.put("type", "ticket.updated");
        frame.put("ticketId", update.ticketId());
        frame.put("ticketNumber", update.ticketNumber());
        frame.put("change", update.change().name());
        return json.writeValueAsString(frame);
    }
}
