package com.opsdesk.common.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Gives every request a correlation id: the caller's {@code X-Correlation-Id} when it looks sane,
 * otherwise a fresh UUID. The id is put into the logging context (every log line carries it), returned
 * in the response header, copied into error bodies and stored with audit and ticket events, so one
 * user report can be traced through the logs.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Correlation-Id";
    public static final String MDC_KEY = "correlationId";
    private static final Pattern ACCEPTABLE = Pattern.compile("[A-Za-z0-9_-]{8,64}");

    /** The correlation id of the current request or job; null outside of both. */
    public static String currentId() {
        return MDC.get(MDC_KEY);
    }

    /** Starts a correlation context for code that does not run inside a request (scheduled jobs). Use try-with-resources. */
    public static JobContext startJobContext(String jobName) {
        String id = jobName + "-" + UUID.randomUUID().toString().substring(0, 8);
        MDC.put(MDC_KEY, id);
        return new JobContext();
    }

    /** Ends the correlation context started by {@link #startJobContext}. */
    public static final class JobContext implements AutoCloseable {
        @Override
        public void close() {
            MDC.remove(MDC_KEY);
        }
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String incoming = request.getHeader(HEADER);
        String id = incoming != null && ACCEPTABLE.matcher(incoming).matches() ? incoming : UUID.randomUUID().toString();
        MDC.put(MDC_KEY, id);
        response.setHeader(HEADER, id);
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.remove(MDC_KEY);
        }
    }
}
