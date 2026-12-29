package com.opsdesk.notifications.ws;

import com.opsdesk.config.OpsDeskProperties;
import com.opsdesk.security.AppUser;
import com.opsdesk.security.CurrentUser;
import jakarta.servlet.http.HttpSession;
import java.net.URI;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

/**
 * Lets a connection through only for a signed-in user (the session cookie already went through the normal security chain)
 * coming from an allowed origin, and remembers who it is for the lifetime of the connection.
 */
@Component
public class NotificationHandshakeInterceptor implements HandshakeInterceptor {

    static final String USER_ID = "opsdesk.userId";
    static final String HTTP_SESSION_ID = "opsdesk.httpSessionId";

    private static final Logger log = LoggerFactory.getLogger(NotificationHandshakeInterceptor.class);

    private final CurrentUser currentUser;
    private final OpsDeskProperties properties;

    public NotificationHandshakeInterceptor(CurrentUser currentUser, OpsDeskProperties properties) {
        this.currentUser = currentUser;
        this.properties = properties;
    }

    @Override
    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response, org.springframework.web.socket.WebSocketHandler handler,
                                   Map<String, Object> attributes) {
        Optional<AppUser> user = currentUser.optional();
        if (user.isEmpty()) {
            response.setStatusCode(HttpStatus.UNAUTHORIZED);
            return false;
        }
        URI uri = request.getURI();
        String own = OriginPolicy.originOf(uri.getScheme(), uri.getHost(), uri.getPort());
        String origin = request.getHeaders().getOrigin();
        if (!OriginPolicy.isAllowed(origin, own, properties.security().corsAllowedOrigins())) {
            log.warn("WebSocket handshake refused: origin {} is not allowed", origin);
            response.setStatusCode(HttpStatus.FORBIDDEN);
            return false;
        }
        attributes.put(USER_ID, user.get().getId());
        if (request instanceof ServletServerHttpRequest servlet) {
            HttpSession session = servlet.getServletRequest().getSession(false);
            if (session != null) {
                attributes.put(HTTP_SESSION_ID, session.getId());
            }
        }
        return true;
    }

    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler handler,
                               Exception exception) {
        // nothing to do
    }
}
