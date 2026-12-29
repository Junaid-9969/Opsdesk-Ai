package com.opsdesk.notifications.api;

/** How many users currently have a live WebSocket connection to this instance. Implemented by the notifications module. */
public interface WebSocketPresence {

    int connectedUsers();
}
