package com.opsdesk.notifications.ws;

import java.io.IOException;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import tools.jackson.databind.json.JsonMapper;

/**
 * Server to client only. The connection is registered after the handshake and announced with a {@code connected} frame;
 * anything the client sends is ignored, and a client that sends more than a keep-alive is disconnected.
 */
@Component
public class NotificationSocketHandler extends TextWebSocketHandler {

    /** A slow client never blocks a sender for longer than this, and never queues more than this many bytes. */
    static final int SEND_TIME_LIMIT_MS = 5_000;
    static final int BUFFER_LIMIT_BYTES = 64 * 1024;
    static final int MAX_INBOUND_BYTES = 64;
    static final int MAX_CONNECTIONS_PER_USER = 10;

    private static final Logger log = LoggerFactory.getLogger(NotificationSocketHandler.class);

    private final SessionRegistry<WebSocketSession> registry;
    private final JsonMapper json;

    public NotificationSocketHandler(SessionRegistry<WebSocketSession> registry, JsonMapper json) {
        this.registry = registry;
        this.json = json;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws IOException {
        UUID userId = userId(session);
        if (userId == null) {
            session.close(CloseStatus.POLICY_VIOLATION.withReason("Not signed in"));
            return;
        }
        WebSocketSession safe = new ConcurrentWebSocketSessionDecorator(session, SEND_TIME_LIMIT_MS, BUFFER_LIMIT_BYTES);
        if (!registry.add(userId, session.getId(), safe)) {
            session.close(CloseStatus.POLICY_VIOLATION.withReason("Too many open connections"));
            return;
        }
        try {
            safe.sendMessage(new TextMessage(WebSocketFrames.connected(json, userId)));
        } catch (Exception ex) {
            drop(userId, session, safe);
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws IOException {
        if (message.getPayloadLength() > MAX_INBOUND_BYTES) {
            session.close(CloseStatus.POLICY_VIOLATION.withReason("This channel is read-only"));
        }
        // otherwise a keep-alive: ignored
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) throws IOException {
        log.debug("WebSocket transport error on {}: {}", session.getId(), exception.getClass().getSimpleName());
        UUID userId = userId(session);
        if (userId != null) {
            registry.remove(userId, session.getId());
        }
        if (session.isOpen()) {
            session.close(CloseStatus.SERVER_ERROR);
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        UUID userId = userId(session);
        if (userId != null) {
            registry.remove(userId, session.getId());
        }
    }

    private void drop(UUID userId, WebSocketSession original, WebSocketSession safe) {
        registry.remove(userId, original.getId());
        try {
            safe.close(CloseStatus.SERVER_ERROR);
        } catch (IOException ignored) {
            // already gone
        }
    }

    static UUID userId(WebSocketSession session) {
        Object value = session.getAttributes().get(NotificationHandshakeInterceptor.USER_ID);
        return value instanceof UUID id ? id : null;
    }
}
