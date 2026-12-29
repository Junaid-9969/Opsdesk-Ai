package com.opsdesk.notifications.ws;

import com.opsdesk.notifications.dto.AppNotificationDto;
import com.opsdesk.notifications.plan.LiveUpdate;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import tools.jackson.databind.json.JsonMapper;

/**
 * Pushes frames to the connections that are open on <em>this</em> application instance. Sending happens on a small
 * background pool so that a slow browser can never delay the request that caused the push. Pushing is best effort: the
 * notification itself is already stored, and a browser that missed a frame sees it the next time it loads the list.
 */
@Component
public class WebSocketPublisher {

    private static final Logger log = LoggerFactory.getLogger(WebSocketPublisher.class);

    private final SessionRegistry<WebSocketSession> registry;
    private final JsonMapper json;
    private final ThreadPoolExecutor executor = new ThreadPoolExecutor(1, 2, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(2_000), runnable -> {
                Thread thread = new Thread(runnable, "ws-push");
                thread.setDaemon(true);
                return thread;
            });

    public WebSocketPublisher(SessionRegistry<WebSocketSession> registry, JsonMapper json) {
        this.registry = registry;
        this.json = json;
    }

    public void pushNotification(UUID userId, AppNotificationDto notification, long unreadCount) {
        if (registry.sessionsOf(userId).isEmpty()) {
            return;
        }
        enqueue(() -> send(userId, WebSocketFrames.notification(json, notification, unreadCount)));
    }

    public void pushTicketUpdated(LiveUpdate update) {
        for (UUID userId : update.recipients()) {
            if (!registry.sessionsOf(userId).isEmpty()) {
                enqueue(() -> send(userId, WebSocketFrames.ticketUpdated(json, update)));
            }
        }
    }

    private void enqueue(Runnable task) {
        try {
            executor.execute(task);
        } catch (RejectedExecutionException ex) {
            log.warn("Live push queue is full; a frame was dropped (the notification itself is stored)");
        }
    }

    private void send(UUID userId, String frame) {
        for (WebSocketSession session : registry.sessionsOf(userId)) {
            try {
                if (session.isOpen()) {
                    session.sendMessage(new TextMessage(frame));
                } else {
                    registry.remove(userId, session.getId());
                }
            } catch (IOException | RuntimeException ex) {
                // too slow, buffer overflow or gone: drop this connection, the browser reconnects
                log.debug("Dropping WebSocket {}: {}", session.getId(), ex.getClass().getSimpleName());
                registry.remove(userId, session.getId());
                try {
                    session.close(CloseStatus.SESSION_NOT_RELIABLE);
                } catch (IOException | RuntimeException ignored) {
                    // already closed
                }
            }
        }
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }
}
