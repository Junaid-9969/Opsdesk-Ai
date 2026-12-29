package com.opsdesk.analytics.api;

/** A label with a count, used for every distribution chart. Mirrors {@code LabelCount} in api.models.ts. */
public record LabelCount(String label, long count) {}
