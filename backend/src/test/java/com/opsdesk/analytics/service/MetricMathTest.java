package com.opsdesk.analytics.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.opsdesk.analytics.api.LabelCount;
import com.opsdesk.analytics.dto.OpenResolvedPoint;
import com.opsdesk.analytics.dto.SlaTrendPoint;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class MetricMathTest {

    @Test
    void percentRoundsToOneDecimal() {
        assertEquals(66.7, MetricMath.percent(2, 3));
        assertEquals(33.3, MetricMath.percent(1, 3));
        assertEquals(100.0, MetricMath.percent(5, 5));
        assertEquals(0.0, MetricMath.percent(0, 4));
        assertEquals(87.5, MetricMath.percent(7, 8));
    }

    @Test
    void percentWithoutDataIsNullNeverZeroOrNaN() {
        assertNull(MetricMath.percent(0, 0));
        assertNull(MetricMath.percent(3, 0));
        assertNull(MetricMath.percent(0, -1));
    }

    @Test
    void minutesRoundToOneDecimalAndKeepMissingValuesMissing() {
        assertEquals(12.3, MetricMath.minutes(12.34));
        assertEquals(12.4, MetricMath.minutes(12.35));
        assertEquals(0.0, MetricMath.minutes(0.0));
        assertNull(MetricMath.minutes(null));
        assertNull(MetricMath.minutes(Double.NaN));
        assertNull(MetricMath.minutes(Double.POSITIVE_INFINITY));
    }

    @Test
    void openVsResolvedFillsEveryDayWithZeros() {
        List<LocalDate> days = List.of(LocalDate.parse("2026-11-10"), LocalDate.parse("2026-11-11"), LocalDate.parse("2026-11-12"));
        List<OpenResolvedPoint> points = MetricMath.openVsResolved(days,
                Map.of(LocalDate.parse("2026-11-10"), 4L), Map.of(LocalDate.parse("2026-11-12"), 2L));
        assertEquals(3, points.size());
        assertEquals(new OpenResolvedPoint(days.get(0), 4, 0), points.get(0));
        assertEquals(new OpenResolvedPoint(days.get(1), 0, 0), points.get(1));
        assertEquals(new OpenResolvedPoint(days.get(2), 0, 2), points.get(2));
    }

    @Test
    void daysOutsideThePeriodAreIgnored() {
        List<LocalDate> days = List.of(LocalDate.parse("2026-11-12"));
        List<OpenResolvedPoint> points = MetricMath.openVsResolved(days,
                Map.of(LocalDate.parse("2026-01-01"), 99L), Map.of());
        assertEquals(1, points.size());
        assertEquals(0, points.get(0).opened());
    }

    @Test
    void slaTrendHasNullComplianceOnDaysWithoutConcludedClocks() {
        List<LocalDate> days = List.of(LocalDate.parse("2026-11-10"), LocalDate.parse("2026-11-11"), LocalDate.parse("2026-11-12"));
        List<SlaTrendPoint> points = MetricMath.slaTrend(days,
                Map.of(LocalDate.parse("2026-11-10"), 3L, LocalDate.parse("2026-11-12"), 1L),
                Map.of(LocalDate.parse("2026-11-10"), 1L, LocalDate.parse("2026-11-12"), 1L));
        assertEquals(75.0, points.get(0).compliancePercent());
        assertEquals(3, points.get(0).met());
        assertEquals(1, points.get(0).breached());
        assertNull(points.get(1).compliancePercent());
        assertEquals(0, points.get(1).met());
        assertEquals(50.0, points.get(2).compliancePercent());
    }

    @Test
    void aDayWithOnlyBreachesIsZeroPercentNotMissing() {
        List<SlaTrendPoint> points = MetricMath.slaTrend(List.of(LocalDate.parse("2026-11-12")),
                Map.of(), Map.of(LocalDate.parse("2026-11-12"), 2L));
        assertEquals(0.0, points.get(0).compliancePercent());
    }

    @Test
    void orderedListsEveryLabelInTheGivenOrderWithZeros() {
        List<LabelCount> result = MetricMath.ordered(Map.of("HIGH", 3L, "LOW", 1L), List.of("CRITICAL", "HIGH", "MEDIUM", "LOW"));
        assertEquals(List.of(new LabelCount("CRITICAL", 0), new LabelCount("HIGH", 3), new LabelCount("MEDIUM", 0),
                new LabelCount("LOW", 1)), result);
    }

    @Test
    void orderedKeepsUnexpectedLabelsAtTheEndInsteadOfDroppingThem() {
        List<LabelCount> result = MetricMath.ordered(Map.of("B_NEW", 2L, "A_NEW", 1L, "HIGH", 5L), List.of("HIGH"));
        assertEquals(List.of(new LabelCount("HIGH", 5), new LabelCount("A_NEW", 1), new LabelCount("B_NEW", 2)), result);
    }

    @Test
    void orderedOfNothingIsAllZeros() {
        List<LabelCount> result = MetricMath.ordered(Map.of(), List.of("NEW", "CLOSED"));
        assertEquals(List.of(new LabelCount("NEW", 0), new LabelCount("CLOSED", 0)), result);
    }
}
