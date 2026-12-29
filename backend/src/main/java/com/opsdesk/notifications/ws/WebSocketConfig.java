package com.opsdesk.notifications.ws;

import com.opsdesk.common.web.ApiPaths;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.standard.ServletServerContainerFactoryBean;

/** The endpoint is {@code /api/v1/ws}; origin and sign-in are checked by {@link NotificationHandshakeInterceptor}. */
@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final NotificationSocketHandler handler;
    private final NotificationHandshakeInterceptor interceptor;

    public WebSocketConfig(NotificationSocketHandler handler, NotificationHandshakeInterceptor interceptor) {
        this.handler = handler;
        this.interceptor = interceptor;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(handler, ApiPaths.BASE + "/ws")
                .addInterceptors(interceptor)
                // Spring's own check is limited to the same origin; ours also knows the configured exact origins
                .setAllowedOriginPatterns("*");
    }

    @Bean
    public static SessionRegistry<WebSocketSession> webSocketSessionRegistry() {
        return new SessionRegistry<>(NotificationSocketHandler.MAX_CONNECTIONS_PER_USER);
    }

    /** Small buffers (the client sends nothing) and a generous idle timeout, since the server pings every 30 seconds. */
    @Bean
    public ServletServerContainerFactoryBean webSocketContainer() {
        ServletServerContainerFactoryBean container = new ServletServerContainerFactoryBean();
        container.setMaxTextMessageBufferSize(1024);
        container.setMaxBinaryMessageBufferSize(1024);
        container.setMaxSessionIdleTimeout(10L * 60 * 1000);
        return container;
    }
}
