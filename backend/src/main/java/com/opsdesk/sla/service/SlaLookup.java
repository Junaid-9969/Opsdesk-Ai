package com.opsdesk.sla.service;

import com.opsdesk.common.jdbc.Jdbc;
import com.opsdesk.sla.calc.SlaClockPlanner.Terms;
import com.opsdesk.sla.calc.WorkSchedule;
import com.opsdesk.tickets.domain.Priority;
import com.opsdesk.tickets.domain.TicketType;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Finds the policy that applies to a ticket and loads the working time of a calendar. */
@Component
public class SlaLookup {

    private final JdbcClient jdbc;

    public SlaLookup(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** The one active policy for this type and priority (a partial unique index guarantees at most one). */
    public Optional<Terms> activeTerms(TicketType type, Priority priority) {
        return jdbc.sql("""
                        SELECT id, name, business_calendar_id, first_response_minutes, resolution_minutes,
                               escalation_threshold_percent
                          FROM sla_policies
                         WHERE ticket_type = :type AND priority = :priority AND active
                        """)
                .param("type", type.name())
                .param("priority", priority.name())
                .query((rs, n) -> new Terms(Jdbc.uuid(rs, "id"), rs.getString("name"),
                        Jdbc.uuid(rs, "business_calendar_id"), rs.getInt("first_response_minutes"),
                        rs.getInt("resolution_minutes"), rs.getInt("escalation_threshold_percent")))
                .optional();
    }

    /** The working time of a calendar; null for "no calendar", which means 24x7. */
    public WorkSchedule schedule(UUID calendarId) {
        if (calendarId == null) {
            return null;
        }
        record Head(String timezone, LocalTime start, LocalTime end) {}
        Head head = jdbc.sql("SELECT timezone, start_time, end_time FROM business_calendars WHERE id = :id")
                .param("id", calendarId)
                .query((rs, n) -> new Head(rs.getString("timezone"), rs.getObject("start_time", LocalTime.class),
                        rs.getObject("end_time", LocalTime.class)))
                .single();
        Set<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
        jdbc.sql("SELECT iso_weekday FROM business_calendar_days WHERE calendar_id = :id")
                .param("id", calendarId)
                .query((rs, n) -> rs.getInt("iso_weekday"))
                .list()
                .forEach(day -> days.add(DayOfWeek.of(day)));
        Set<LocalDate> holidays = new HashSet<>(jdbc
                .sql("SELECT holiday_date FROM business_calendar_holidays WHERE calendar_id = :id")
                .param("id", calendarId)
                .query((rs, n) -> rs.getObject("holiday_date", LocalDate.class))
                .list());
        return new WorkSchedule(ZoneId.of(head.timezone()), head.start(), head.end(), days, holidays);
    }
}
