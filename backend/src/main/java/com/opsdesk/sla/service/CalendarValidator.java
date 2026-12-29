package com.opsdesk.sla.service;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.util.Texts;
import com.opsdesk.sla.dto.HolidayDto;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

/** Rules for a business calendar that need no database. */
public final class CalendarValidator {

    public static final int MAX_HOLIDAYS = 366;

    private static final Pattern TIME = Pattern.compile("^([01]\\d|2[0-3]):[0-5]\\d$");
    private static final LocalDate EARLIEST = LocalDate.of(2000, 1, 1);
    private static final LocalDate LATEST = LocalDate.of(2100, 12, 31);

    private CalendarValidator() {}

    /** A calendar that passed every rule, in the shape it is stored. */
    public record Validated(String name, String timezone, LocalTime start, LocalTime end, List<Integer> workDays,
                            List<HolidayDto> holidays) {}

    public static Validated validate(String name, String timezone, List<Integer> workDays, String startTime,
                                     String endTime, List<HolidayDto> holidays) {
        String cleanName = Texts.cleanSingleLine(name);
        if (cleanName == null || cleanName.length() < 2 || cleanName.length() > 80) {
            throw ApiException.validation("name", "The name must be between 2 and 80 characters.");
        }
        String zone = timezone == null ? "" : timezone.trim();
        // region ids only ("Europe/Berlin", "UTC"): fixed offsets such as "+02:00" do not follow daylight saving time
        if (zone.isEmpty() || !ZoneId.getAvailableZoneIds().contains(zone)) {
            throw ApiException.validation("timezone", "Use an IANA time zone such as Europe/Berlin or Asia/Kolkata.");
        }
        LocalTime start = time("startTime", startTime);
        LocalTime end = time("endTime", endTime);
        if (!start.isBefore(end)) {
            throw ApiException.validation("endTime",
                    "The working day must end after it starts (a window that crosses midnight is not supported).");
        }
        Set<Integer> days = new TreeSet<>();
        if (workDays != null) {
            for (Integer day : workDays) {
                if (day == null || day < 1 || day > 7) {
                    throw ApiException.validation("workDays", "Work days are numbered 1 (Monday) to 7 (Sunday).");
                }
                days.add(day);
            }
        }
        if (days.isEmpty()) {
            throw ApiException.validation("workDays", "Choose at least one working day.");
        }
        List<HolidayDto> cleanHolidays = holidays(holidays);
        return new Validated(cleanName, zone, start, end, List.copyOf(days), cleanHolidays);
    }

    private static LocalTime time(String field, String value) {
        String text = value == null ? "" : value.trim();
        if (!TIME.matcher(text).matches()) {
            throw ApiException.validation(field, "Use the 24-hour format HH:mm, for example 09:00.");
        }
        return LocalTime.parse(text);
    }

    private static List<HolidayDto> holidays(List<HolidayDto> holidays) {
        if (holidays == null || holidays.isEmpty()) {
            return List.of();
        }
        if (holidays.size() > MAX_HOLIDAYS) {
            throw ApiException.validation("holidays", "A calendar can have at most " + MAX_HOLIDAYS + " holidays.");
        }
        Set<LocalDate> seen = new HashSet<>();
        List<HolidayDto> result = new ArrayList<>();
        for (HolidayDto holiday : holidays) {
            if (holiday == null || holiday.date() == null) {
                throw ApiException.validation("holidays", "Every holiday needs a date.");
            }
            if (holiday.date().isBefore(EARLIEST) || holiday.date().isAfter(LATEST)) {
                throw ApiException.validation("holidays", "Holiday dates must be between 2000 and 2100.");
            }
            if (!seen.add(holiday.date())) {
                throw ApiException.validation("holidays", "The date " + holiday.date() + " is listed twice.");
            }
            String label = Texts.cleanSingleLine(holiday.name());
            if (label == null || label.isEmpty() || label.length() > 100) {
                throw ApiException.validation("holidays", "Every holiday needs a name of at most 100 characters.");
            }
            result.add(new HolidayDto(holiday.date(), label));
        }
        result.sort(Comparator.comparing(HolidayDto::date));
        return List.copyOf(result);
    }
}
