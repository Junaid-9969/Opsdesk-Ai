package com.opsdesk.sla.service;

import com.opsdesk.audit.AuditAction;
import com.opsdesk.audit.AuditEntityType;
import com.opsdesk.audit.AuditService;
import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.jdbc.Jdbc;
import com.opsdesk.sla.dto.BusinessCalendarDto;
import com.opsdesk.sla.dto.BusinessCalendarUpsertRequest;
import com.opsdesk.sla.dto.HolidayDto;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Business calendars. A change applies to everything that is computed from now on; deadlines that were already stored on
 * tickets are not recomputed. Calendars cannot be deleted (policies and tickets refer to them).
 */
@Service
public class BusinessCalendarService {

    private final JdbcClient jdbc;
    private final AuditService audit;
    private final Clock clock;

    public BusinessCalendarService(JdbcClient jdbc, AuditService audit, Clock clock) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<BusinessCalendarDto> list() {
        record Head(UUID id, String name, String timezone, LocalTime start, LocalTime end) {}
        List<Head> heads = jdbc.sql("SELECT id, name, timezone, start_time, end_time FROM business_calendars ORDER BY lower(name)")
                .query((rs, n) -> new Head(Jdbc.uuid(rs, "id"), rs.getString("name"), rs.getString("timezone"),
                        rs.getObject("start_time", LocalTime.class), rs.getObject("end_time", LocalTime.class)))
                .list();
        Map<UUID, List<Integer>> days = new HashMap<>();
        jdbc.sql("SELECT calendar_id, iso_weekday FROM business_calendar_days ORDER BY iso_weekday")
                .query((rs, n) -> Map.entry(Jdbc.uuid(rs, "calendar_id"), rs.getInt("iso_weekday")))
                .list()
                .forEach(e -> days.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).add(e.getValue()));
        Map<UUID, List<HolidayDto>> holidays = new HashMap<>();
        jdbc.sql("SELECT calendar_id, holiday_date, name FROM business_calendar_holidays ORDER BY holiday_date")
                .query((rs, n) -> Map.entry(Jdbc.uuid(rs, "calendar_id"),
                        new HolidayDto(rs.getObject("holiday_date", LocalDate.class), rs.getString("name"))))
                .list()
                .forEach(e -> holidays.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).add(e.getValue()));
        return heads.stream()
                .map(h -> new BusinessCalendarDto(h.id(), h.name(), h.timezone(), days.getOrDefault(h.id(), List.of()),
                        h.start().toString(), h.end().toString(), holidays.getOrDefault(h.id(), List.of())))
                .toList();
    }

    @Transactional
    public BusinessCalendarDto create(BusinessCalendarUpsertRequest request) {
        CalendarValidator.Validated calendar = validate(request);
        UUID id = UUID.randomUUID();
        checkName(id, calendar.name());
        try {
            jdbc.sql("""
                            INSERT INTO business_calendars (id, name, timezone, start_time, end_time, created_at, updated_at)
                            VALUES (:id, :name, :tz, :start, :end, :now, :now)
                            """)
                    .param("id", id).param("name", calendar.name()).param("tz", calendar.timezone())
                    .param("start", calendar.start()).param("end", calendar.end())
                    .param("now", Jdbc.ts(clock.instant()))
                    .update();
        } catch (DataIntegrityViolationException ex) {
            throw ApiException.validation("name", "A calendar with this name already exists.");
        }
        replaceChildren(id, calendar);
        BusinessCalendarDto created = get(id);
        audit.record(AuditAction.CALENDAR_CREATED, AuditEntityType.BUSINESS_CALENDAR, id,
                "Business calendar '" + calendar.name() + "' created", describe(created));
        return created;
    }

    @Transactional
    public BusinessCalendarDto update(UUID id, BusinessCalendarUpsertRequest request) {
        BusinessCalendarDto before = get(id);
        CalendarValidator.Validated calendar = validate(request);
        checkName(id, calendar.name());
        try {
            jdbc.sql("""
                            UPDATE business_calendars SET name = :name, timezone = :tz, start_time = :start, end_time = :end,
                                updated_at = :now, version = version + 1
                             WHERE id = :id
                            """)
                    .param("id", id).param("name", calendar.name()).param("tz", calendar.timezone())
                    .param("start", calendar.start()).param("end", calendar.end())
                    .param("now", Jdbc.ts(clock.instant()))
                    .update();
        } catch (DataIntegrityViolationException ex) {
            throw ApiException.validation("name", "A calendar with this name already exists.");
        }
        replaceChildren(id, calendar);
        BusinessCalendarDto after = get(id);
        Map<String, String> was = describe(before);
        Map<String, String> changes = new LinkedHashMap<>();
        describe(after).forEach((key, value) -> {
            if (!Objects.equals(was.get(key), value)) {
                changes.put(key, was.get(key) + " -> " + value);
            }
        });
        if (!changes.isEmpty()) {
            audit.record(AuditAction.CALENDAR_UPDATED, AuditEntityType.BUSINESS_CALENDAR, id,
                    "Business calendar '" + calendar.name() + "' updated", changes);
        }
        return after;
    }

    // ---- helpers ------------------------------------------------------------------------------

    private static CalendarValidator.Validated validate(BusinessCalendarUpsertRequest r) {
        return CalendarValidator.validate(r.name(), r.timezone(), r.workDays(), r.startTime(), r.endTime(), r.holidays());
    }

    private void checkName(UUID self, String name) {
        boolean taken = jdbc.sql("SELECT EXISTS (SELECT 1 FROM business_calendars WHERE lower(name) = lower(:name) AND id <> :self)")
                .param("name", name).param("self", self).query(Boolean.class).single();
        if (taken) {
            throw ApiException.validation("name", "A calendar with this name already exists.");
        }
    }

    private void replaceChildren(UUID id, CalendarValidator.Validated calendar) {
        jdbc.sql("DELETE FROM business_calendar_days WHERE calendar_id = :id").param("id", id).update();
        jdbc.sql("DELETE FROM business_calendar_holidays WHERE calendar_id = :id").param("id", id).update();
        for (Integer day : calendar.workDays()) {
            jdbc.sql("INSERT INTO business_calendar_days (calendar_id, iso_weekday) VALUES (:id, :day)")
                    .param("id", id).param("day", day).update();
        }
        for (HolidayDto holiday : calendar.holidays()) {
            jdbc.sql("INSERT INTO business_calendar_holidays (calendar_id, holiday_date, name) VALUES (:id, :date, :name)")
                    .param("id", id).param("date", holiday.date()).param("name", holiday.name()).update();
        }
    }

    private BusinessCalendarDto get(UUID id) {
        return list().stream().filter(c -> c.id().equals(id)).findFirst()
                .orElseThrow(() -> ApiException.notFound("Business calendar"));
    }

    private static Map<String, String> describe(BusinessCalendarDto c) {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("name", c.name());
        map.put("timezone", c.timezone());
        map.put("workDays", c.workDays().toString());
        map.put("hours", c.startTime() + "-" + c.endTime());
        map.put("holidays", c.holidays().size() + " day(s)");
        return map;
    }
}
