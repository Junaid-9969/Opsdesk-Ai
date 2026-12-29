package com.opsdesk.common.error;

import com.opsdesk.common.web.CorrelationIdFilter;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;

/** Builds {@link ApiError} bodies. Shared by the exception handler and the security filters. */
public final class ApiErrors {

    private ApiErrors() {}

    public static ApiError of(ErrorCode code, String message, String path, List<FieldErrorDto> fieldErrors) {
        HttpStatus status = code.status();
        return new ApiError(
                Instant.now(),
                status.value(),
                status.getReasonPhrase(),
                code.name(),
                message,
                path,
                CorrelationIdFilter.currentId(),
                fieldErrors == null ? List.of() : fieldErrors);
    }

    /** Maps a bare HTTP status (from a framework exception) to the closest application error code. */
    public static ErrorCode codeFor(int status) {
        return switch (status) {
            case 400 -> ErrorCode.MALFORMED_REQUEST;
            case 401 -> ErrorCode.AUTHENTICATION_REQUIRED;
            case 403 -> ErrorCode.ACCESS_DENIED;
            case 404 -> ErrorCode.NOT_FOUND;
            case 405 -> ErrorCode.METHOD_NOT_ALLOWED;
            case 409 -> ErrorCode.CONFLICT;
            case 413 -> ErrorCode.PAYLOAD_TOO_LARGE;
            case 415 -> ErrorCode.UNSUPPORTED_MEDIA_TYPE;
            case 429 -> ErrorCode.RATE_LIMITED;
            default -> status >= 500 ? ErrorCode.INTERNAL_ERROR : ErrorCode.MALFORMED_REQUEST;
        };
    }
}
