package com.opsdesk.common.web;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Optional;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** Read-only access to facts about the HTTP request that is being served on the current thread. */
public final class RequestContext {

    private RequestContext() {}

    /**
     * The client address as seen by the application. Behind a reverse proxy, set
     * {@code OPSDESK_FORWARD_HEADERS=native} so that Tomcat resolves X-Forwarded-For from the trusted proxy.
     */
    public static Optional<String> clientIp() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes servlet) {
            HttpServletRequest request = servlet.getRequest();
            return Optional.ofNullable(request.getRemoteAddr());
        }
        return Optional.empty();
    }
}
