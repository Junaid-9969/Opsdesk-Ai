package com.opsdesk.sla.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** Times are "HH:mm" in the calendar's own time zone; the window must not cross midnight. */
public record BusinessCalendarUpsertRequest(
        @NotBlank @Size(min = 2, max = 80) String name,
        @NotBlank @Size(max = 60) String timezone,
        @NotNull @Size(min = 1, max = 7) List<@NotNull Integer> workDays,
        @NotBlank String startTime,
        @NotBlank String endTime,
        @NotNull @Size(max = 366) List<@NotNull @Valid HolidayDto> holidays) {}
