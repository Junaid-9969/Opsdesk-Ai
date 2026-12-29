package com.opsdesk.notifications.ws;

import com.opsdesk.notifications.api.WebSocketPresence;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketSession;

/** Reports how many users are connected to this instance (shown on the administrator's system status page). */
@Component
public class WebSocketPresenceImpl implements WebSocketPresence {

    private final SessionRegistry<WebSocketSession> registry;

    public WebSocketPresenceImpl(SessionRegistry<WebSocketSession> registry) {
        this.registry = registry;
    }

    @Override
    public int connectedUsers() {
        return registry.connectedUsers();
    }
}
