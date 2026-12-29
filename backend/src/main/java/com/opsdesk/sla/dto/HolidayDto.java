package com.opsdesk.sla.dto;

import java.time.LocalDate;

/** A day on which a business calendar does not work. */
public record HolidayDto(LocalDate date, String name) {}
