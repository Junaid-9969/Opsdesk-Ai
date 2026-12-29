package com.opsdesk.notifications.ws;

import com.opsdesk.common.jdbc.Jdbc;
import java.io.IOException;
import java.time.Clock;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PingMessage;
import org.springframework.web.socket.WebSocketSession;

/**
 * Housekeeping for open connections, run every 30 seconds: forgets closed ones, closes connections of users who were
 * disabled or whose login session ended (sign-out, expiry, forced revoke), and pings the rest so that dead connections
 * are noticed.
 */
@Component
public class WebSocketSessionGuard {

    private static final Logger log = LoggerFactory.getLogger(WebSocketSessionGuard.class);

    private final SessionRegistry<WebSocketSession> registry;
    private final JdbcClient jdbc;
    private final Clock clock;

    public WebSocketSessionGuard(SessionRegistry<WebSocketSession> registry, JdbcClient jdbc, Clock clock) {
        this.registry = registry;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public void sweep() {
        Map<UUID, Map<String, WebSocketSession>> snapshot = registry.snapshot();
        if (snapshot.isEmpty()) {
            return;
        }
        Set<String> httpSessions = new LinkedHashSet<>();
        snapshot.values().forEach(sessions -> sessions.values().forEach(s -> {
            Object id = s.getAttributes().get(NotificationHandshakeInterceptor.HTTP_SESSION_ID);
            if (id instanceof String text) {
                httpSessions.add(text);
            }
        }));
        Set<UUID> activeUsers = new HashSet<>(jdbc.sql("SELECT id FROM users WHERE id IN (:ids) AND status = 'ACTIVE'")
                .param("ids", snapshot.keySet())
                .query((rs, n) -> Jdbc.uuid(rs, "id"))
                .list());
        Set<String> liveHttp = httpSessions.isEmpty() ? Set.of() : new HashSet<>(
                jdbc.sql("SELECT session_id FROM spring_session WHERE session_id IN (:ids) AND expiry_time > :now")
                        .param("ids", httpSessions)
                        .param("now", clock.millis())
                        .query((rs, n) -> rs.getString("session_id").trim())
                        .list());

        snapshot.forEach((userId, sessions) -> sessions.forEach((sessionId, session) -> {
            if (!session.isOpen()) {
                registry.remove(userId, sessionId);
                return;
            }
            Object http = session.getAttributes().get(NotificationHandshakeInterceptor.HTTP_SESSION_ID);
            if (!activeUsers.contains(userId)) {
                close(userId, sessionId, session, CloseStatus.POLICY_VIOLATION.withReason("Account disabled"));
            } else if (http instanceof String text && !liveHttp.contains(text)) {
                close(userId, sessionId, session, CloseStatus.POLICY_VIOLATION.withReason("Signed out"));
            } else {
                try {
                    session.sendMessage(new PingMessage());
                } catch (IOException | RuntimeException ex) {
                    close(userId, sessionId, session, CloseStatus.SESSION_NOT_RELIABLE);
                }
            }
        }));
    }

    private void close(UUID userId, String sessionId, WebSocketSession session, CloseStatus status) {
        registry.remove(userId, sessionId);
        try {
            session.close(status);
        } catch (IOException | RuntimeException ex) {
            log.debug("WebSocket {} was already closed", sessionId);
        }
    }
}
