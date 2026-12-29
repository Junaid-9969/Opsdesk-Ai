package com.opsdesk.notifications.ws;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Per instance (the connections live in this instance's memory), so no advisory lock. */
@Component
@ConditionalOnProperty(prefix = "opsdesk.scheduling", name = "enabled", havingValue = "true", matchIfMissing = true)
public class WebSocketSweepJob {

    private static final Logger log = LoggerFactory.getLogger(WebSocketSweepJob.class);

    private final WebSocketSessionGuard guard;

    public WebSocketSweepJob(WebSocketSessionGuard guard) {
        this.guard = guard;
    }

    @Scheduled(fixedDelay = 30_000, initialDelay = 30_000)
    public void sweep() {
        try {
            guard.sweep();
        } catch (RuntimeException ex) {
            log.warn("WebSocket sweep failed: {}", ex.toString());
        }
    }
}
