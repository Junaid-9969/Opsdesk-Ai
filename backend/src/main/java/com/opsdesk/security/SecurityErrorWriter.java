package com.opsdesk.security;

import com.opsdesk.common.error.ApiError;
import com.opsdesk.common.error.ApiErrors;
import com.opsdesk.common.error.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Writes the standard {@link ApiError} JSON for failures that happen inside the security filter chain,
 * where the {@code @RestControllerAdvice} cannot reach: 401 (not signed in), 403 (not allowed, bad CSRF token)
 * and the "must change password" gate.
 */
@Component
public class SecurityErrorWriter {

    private final JsonMapper mapper;

    public SecurityErrorWriter(JsonMapper mapper) {
        this.mapper = mapper;
    }

    public void unauthenticated(HttpServletRequest request, HttpServletResponse response, AuthenticationException ex)
            throws IOException {
        write(request, response, ErrorCode.AUTHENTICATION_REQUIRED, "Authentication is required. Please sign in.");
    }

    public void accessDenied(HttpServletRequest request, HttpServletResponse response, AccessDeniedException ex)
            throws IOException {
        if (ex instanceof CsrfException) {
            write(request, response, ErrorCode.CSRF_TOKEN_INVALID,
                    "The security token is missing or has expired. Reload the page and try again.");
        } else {
            write(request, response, ErrorCode.ACCESS_DENIED, "You do not have permission to perform this action.");
        }
    }

    public void write(HttpServletRequest request, HttpServletResponse response, ErrorCode code, String message)
            throws IOException {
        ApiError body = ApiErrors.of(code, message, request.getRequestURI(), null);
        response.setStatus(code.status().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(mapper.writeValueAsString(body));
    }
}
