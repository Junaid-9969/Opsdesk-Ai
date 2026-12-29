package com.opsdesk.common.error;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

/**
 * The body of every non-2xx response. Mirrors {@code ApiError} in api.models.ts.
 * The message is always safe to show to a user: no stack traces, SQL or class names.
 */
public record ApiError(
        Instant timestamp,
        int status,
        String error,
        String code,
        String message,
        String path,
        String correlationId,
        @JsonInclude(JsonInclude.Include.NON_EMPTY) List<FieldErrorDto> fieldErrors) {}
