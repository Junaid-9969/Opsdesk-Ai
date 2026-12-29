package com.opsdesk.common.error;

import java.util.List;

/**
 * The one exception type that services throw for expected, user-facing failures.
 * {@link GlobalExceptionHandler} turns it into an {@link ApiError} with the matching HTTP status.
 *
 * <p>Use the static factories; the message must be safe to show to the end user. The stack trace is
 * deliberately not captured: these are normal control flow, not bugs.
 */
public class ApiException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final ErrorCode code;
    private final transient List<FieldErrorDto> fieldErrors;
    private final Long retryAfterSeconds;

    protected ApiException(ErrorCode code, String message, List<FieldErrorDto> fieldErrors, Long retryAfterSeconds) {
        super(message, null, false, false);
        this.code = code;
        this.fieldErrors = fieldErrors == null ? List.of() : List.copyOf(fieldErrors);
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public ErrorCode code() {
        return code;
    }

    public List<FieldErrorDto> fieldErrors() {
        return fieldErrors;
    }

    /** Seconds the client should wait; only set for RATE_LIMITED. */
    public Long retryAfterSeconds() {
        return retryAfterSeconds;
    }

    // ---- factories -------------------------------------------------------------------------

    /** 404. Also use this when the caller may not see the resource, so that its existence is not revealed. */
    public static ApiException notFound(String what) {
        return new ApiException(ErrorCode.NOT_FOUND, what + " was not found.", null, null);
    }

    public static ApiException forbidden(String message) {
        return new ApiException(ErrorCode.ACCESS_DENIED, message, null, null);
    }

    public static ApiException unauthenticated() {
        return new ApiException(ErrorCode.AUTHENTICATION_REQUIRED, "Authentication is required.", null, null);
    }

    public static ApiException invalidCredentials() {
        return new ApiException(ErrorCode.INVALID_CREDENTIALS, "The e-mail address or password is incorrect.", null, null);
    }

    /** 409: the resource changed or already exists. */
    public static ApiException conflict(String message) {
        return new ApiException(ErrorCode.CONFLICT, message, null, null);
    }

    /** 409: a workflow transition that the state machine does not allow. */
    public static ApiException invalidTransition(String message) {
        return new ApiException(ErrorCode.INVALID_STATE_TRANSITION, message, null, null);
    }

    /** 422: the request is well-formed but breaks a business rule. */
    public static ApiException businessRule(String message) {
        return new ApiException(ErrorCode.BUSINESS_RULE_VIOLATION, message, null, null);
    }

    /** 400 with a single field error. */
    public static ApiException validation(String field, String message) {
        return new ApiException(ErrorCode.VALIDATION_FAILED, "The request is not valid.",
                List.of(new FieldErrorDto(field, message)), null);
    }

    public static ApiException validation(List<FieldErrorDto> errors) {
        return new ApiException(ErrorCode.VALIDATION_FAILED, "The request is not valid.", errors, null);
    }

    public static ApiException malformed(String message) {
        return new ApiException(ErrorCode.MALFORMED_REQUEST, message, null, null);
    }

    public static ApiException payloadTooLarge(String message) {
        return new ApiException(ErrorCode.PAYLOAD_TOO_LARGE, message, null, null);
    }

    public static ApiException unsupportedMediaType(String message) {
        return new ApiException(ErrorCode.UNSUPPORTED_MEDIA_TYPE, message, null, null);
    }

    public static ApiException rateLimited(String message, long retryAfterSeconds) {
        return new ApiException(ErrorCode.RATE_LIMITED, message, null, Math.max(1, retryAfterSeconds));
    }

    /** 503: no AI provider is configured, or AI is switched off. The app keeps working without it. */
    public static ApiException aiUnavailable(String message) {
        return new ApiException(ErrorCode.AI_UNAVAILABLE, message, null, null);
    }

    /** 502: the AI provider failed or returned something unusable. */
    public static ApiException aiProviderError(String message) {
        return new ApiException(ErrorCode.AI_PROVIDER_ERROR, message, null, null);
    }
}
