package com.opsdesk.analytics.service;

import com.opsdesk.analytics.api.LabelCount;
import com.opsdesk.analytics.dto.OpenResolvedPoint;
import com.opsdesk.analytics.dto.SlaTrendPoint;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The arithmetic behind the dashboards. An empty denominator never becomes 0 % or NaN: it becomes "no data" (null). */
public final class MetricMath {

    private MetricMath() {}

    /** {@code part / whole} as a percentage with one decimal; null when {@code whole} is 0. */
    public static Double percent(long part, long whole) {
        if (whole <= 0) {
            return null;
        }
        return BigDecimal.valueOf(part * 100.0 / whole).setScale(1, RoundingMode.HALF_UP).doubleValue();
    }

    /** Minutes with one decimal; null stays null. */
    public static Double minutes(Double value) {
        if (value == null || value.isNaN() || value.isInfinite()) {
            return null;
        }
        return BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP).doubleValue();
    }

    public static List<OpenResolvedPoint> openVsResolved(List<LocalDate> days, Map<LocalDate, Long> opened,
                                                         Map<LocalDate, Long> resolved) {
        List<OpenResolvedPoint> points = new ArrayList<>(days.size());
        for (LocalDate day : days) {
            points.add(new OpenResolvedPoint(day, opened.getOrDefault(day, 0L), resolved.getOrDefault(day, 0L)));
        }
        return points;
    }

    public static List<SlaTrendPoint> slaTrend(List<LocalDate> days, Map<LocalDate, Long> met,
                                               Map<LocalDate, Long> breached) {
        List<SlaTrendPoint> points = new ArrayList<>(days.size());
        for (LocalDate day : days) {
            long m = met.getOrDefault(day, 0L);
            long b = breached.getOrDefault(day, 0L);
            points.add(new SlaTrendPoint(day, percent(m, m + b), m, b));
        }
        return points;
    }

    /**
     * Counts in a fixed display order, every label of {@code order} present (zero when absent). Labels that are not
     * in {@code order} follow, alphabetically, so that unexpected data is shown rather than silently dropped.
     */
    public static List<LabelCount> ordered(Map<String, Long> counts, List<String> order) {
        Map<String, Long> result = new LinkedHashMap<>();
        for (String label : order) {
            result.put(label, counts.getOrDefault(label, 0L));
        }
        counts.keySet().stream().filter(label -> !result.containsKey(label)).sorted()
                .forEach(label -> result.put(label, counts.get(label)));
        List<LabelCount> list = new ArrayList<>(result.size());
        result.forEach((label, count) -> list.add(new LabelCount(label, count)));
        return list;
    }
}
