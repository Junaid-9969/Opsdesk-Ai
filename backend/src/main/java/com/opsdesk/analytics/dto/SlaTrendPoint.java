package com.opsdesk.analytics.dto;

import java.time.LocalDate;

/** SLA clocks that concluded on one day. {@code compliancePercent} is null on days where none concluded. */
public record SlaTrendPoint(LocalDate date, Double compliancePercent, long met, long breached) {}
