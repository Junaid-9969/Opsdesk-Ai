package com.opsdesk.common.error;

/** One validation problem, attached to a request field. */
public record FieldErrorDto(String field, String message) {}
