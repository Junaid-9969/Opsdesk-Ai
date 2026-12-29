package com.opsdesk.sla.dto;

import java.util.List;
import java.util.UUID;

/** {@code BusinessCalendar} in api.models.ts. Work days are ISO weekdays (1 = Monday ... 7 = Sunday). */
public record BusinessCalendarDto(UUID id, String name, String timezone, List<Integer> workDays, String startTime,
                                  String endTime, List<HolidayDto> holidays) {}
