package com.opsdesk.common.error;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Turns every failure into the one {@link ApiError} JSON shape.
 *
 * <ul>
 *   <li>{@link ApiException}: the status and message chosen by the service.
 *   <li>Spring MVC's own exceptions (bad JSON, missing parameter, unknown URL, wrong method ...): handled by the
 *       parent class and re-wrapped into {@link ApiError}.
 *   <li>Anything unexpected: logged with its stack trace on the server, answered with a generic 500 and the
 *       correlation id, so a user can quote the id without ever seeing internals.
 * </ul>
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    // ---- application exceptions ------------------------------------------------------------

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiError> handleApi(ApiException ex, HttpServletRequest request) {
        if (ex.code().status().is5xxServerError()) {
            log.error("Request failed with {}: {}", ex.code(), ex.getMessage());
        } else {
            log.debug("Request rejected with {}: {}", ex.code(), ex.getMessage());
        }
        ApiError body = ApiErrors.of(ex.code(), ex.getMessage(), request.getRequestURI(), ex.fieldErrors());
        ResponseEntity.BodyBuilder response = ResponseEntity.status(ex.code().status());
        if (ex.retryAfterSeconds() != null) {
            response.header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.retryAfterSeconds()));
        }
        return response.body(body);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiError> handleConstraintViolation(ConstraintViolationException ex, HttpServletRequest request) {
        List<FieldErrorDto> errors = new ArrayList<>();
        for (ConstraintViolation<?> violation : ex.getConstraintViolations()) {
            errors.add(new FieldErrorDto(lastPathNode(violation.getPropertyPath().toString()), violation.getMessage()));
        }
        return validationResponse(errors, request.getRequestURI());
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiError> handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
        log.debug("Access denied: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiErrors.of(
                ErrorCode.ACCESS_DENIED, "You do not have permission to perform this action.", request.getRequestURI(), null));
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiError> handleAuthentication(AuthenticationException ex, HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ApiErrors.of(
                ErrorCode.AUTHENTICATION_REQUIRED, "Authentication is required.", request.getRequestURI(), null));
    }

    /** Two people edited the same record (a JPA @Version check failed). */
    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<ApiError> handleOptimisticLock(OptimisticLockingFailureException ex, HttpServletRequest request) {
        log.debug("Optimistic locking conflict: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ApiErrors.of(
                ErrorCode.CONFLICT, "This record was changed by someone else. Reload it and try again.",
                request.getRequestURI(), null));
    }

    /** A database constraint rejected the change. The SQL detail stays in the server log. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiError> handleIntegrity(DataIntegrityViolationException ex, HttpServletRequest request) {
        log.warn("Data integrity violation", ex);
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ApiErrors.of(
                ErrorCode.CONFLICT, "The change conflicts with existing data.", request.getRequestURI(), null));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unhandled exception while serving {} {}", request.getMethod(), request.getRequestURI(), ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(ApiErrors.of(
                ErrorCode.INTERNAL_ERROR,
                "Something went wrong on our side. Please try again; if it keeps happening, quote the correlation id.",
                request.getRequestURI(), null));
    }

    // ---- Spring MVC exceptions (parent class dispatches to the methods below) --------------

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<FieldErrorDto> errors = new ArrayList<>();
        for (ObjectError error : ex.getBindingResult().getAllErrors()) {
            String field = error instanceof FieldError fe ? fe.getField() : error.getObjectName();
            errors.add(new FieldErrorDto(field, error.getDefaultMessage() == null ? "Invalid value." : error.getDefaultMessage()));
        }
        return asObject(validationResponse(errors, path(request)));
    }

    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<FieldErrorDto> errors = new ArrayList<>();
        ex.getParameterValidationResults().forEach(result -> {
            String name = result.getMethodParameter().getParameterName();
            result.getResolvableErrors().forEach(error -> errors.add(new FieldErrorDto(
                    name == null ? "parameter" : name,
                    error.getDefaultMessage() == null ? "Invalid value." : error.getDefaultMessage())));
        });
        return asObject(validationResponse(errors, path(request)));
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(
            HttpMessageNotReadableException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        log.debug("Unreadable request body: {}", ex.getMessage());
        return asObject(ResponseEntity.badRequest().body(ApiErrors.of(
                ErrorCode.MALFORMED_REQUEST, "The request body is missing or is not valid JSON.", path(request), null)));
    }

    @Override
    protected ResponseEntity<Object> handleMaxUploadSizeExceededException(
            MaxUploadSizeExceededException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return asObject(ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).body(ApiErrors.of(
                ErrorCode.PAYLOAD_TOO_LARGE, "The upload is larger than the allowed size.", path(request), null)));
    }

    /** Fallback for all other framework exceptions: keep the status, replace the body with {@link ApiError}. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception ex, Object body, HttpHeaders headers, HttpStatusCode statusCode, WebRequest request) {
        ResponseEntity<Object> parent = super.handleExceptionInternal(ex, body, headers, statusCode, request);
        String detail = parent != null && parent.getBody() instanceof ProblemDetail problem ? problem.getDetail() : null;
        ErrorCode code = ApiErrors.codeFor(statusCode.value());
        String message = detail != null && !detail.isBlank() && statusCode.is4xxClientError()
                ? detail
                : "The request could not be processed.";
        if (statusCode.is5xxServerError()) {
            log.error("Framework exception {}", ex.getClass().getSimpleName(), ex);
        }
        HttpHeaders responseHeaders = new HttpHeaders();
        if (parent != null) {
            responseHeaders.putAll(parent.getHeaders());
            responseHeaders.remove(HttpHeaders.CONTENT_TYPE);
        }
        ApiError error = ApiErrors.of(code, message, path(request), null);
        return new ResponseEntity<>(error, responseHeaders, statusCode);
    }

    // ---- helpers ---------------------------------------------------------------------------

    private static ResponseEntity<ApiError> validationResponse(List<FieldErrorDto> errors, String path) {
        return ResponseEntity.badRequest().body(
                ApiErrors.of(ErrorCode.VALIDATION_FAILED, "The request is not valid.", path, errors));
    }

    @SuppressWarnings("unchecked")
    private static ResponseEntity<Object> asObject(ResponseEntity<?> response) {
        return (ResponseEntity<Object>) response;
    }

    private static String path(WebRequest request) {
        return request instanceof ServletWebRequest servlet ? servlet.getRequest().getRequestURI() : null;
    }

    private static String lastPathNode(String propertyPath) {
        int dot = propertyPath.lastIndexOf('.');
        return dot >= 0 ? propertyPath.substring(dot + 1) : propertyPath;
    }
}
