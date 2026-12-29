package com.opsdesk.analytics.dto;

import java.time.LocalDate;

/** Tickets opened and resolved on one calendar day (UTC). Every day of the period is present, with zeros. */
public record OpenResolvedPoint(LocalDate date, long opened, long resolved) {}
