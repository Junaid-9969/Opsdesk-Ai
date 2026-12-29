package com.opsdesk.sla.service;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.util.Texts;
import java.util.Locale;

/** Rules for an SLA policy that need no database. */
public final class SlaPolicyValidator {

    /** One year of minutes: far beyond any sensible target, small enough to rule out typing mistakes. */
    public static final int MAX_MINUTES = 525_600;

    private SlaPolicyValidator() {}

    /** @return the cleaned name */
    public static String validate(String name, Integer firstResponseMinutes, Integer resolutionMinutes,
                                  Integer thresholdPercent) {
        String clean = Texts.cleanSingleLine(name);
        if (clean == null || clean.length() < 2 || clean.length() > 120) {
            throw ApiException.validation("name", "The name must be between 2 and 120 characters.");
        }
        if (firstResponseMinutes == null || firstResponseMinutes < 1 || firstResponseMinutes > MAX_MINUTES) {
            throw ApiException.validation("firstResponseMinutes",
                    "The first response target must be between 1 and " + MAX_MINUTES + " minutes.");
        }
        if (resolutionMinutes == null || resolutionMinutes < 1 || resolutionMinutes > MAX_MINUTES) {
            throw ApiException.validation("resolutionMinutes",
                    "The resolution target must be between 1 and " + MAX_MINUTES + " minutes.");
        }
        if (resolutionMinutes < firstResponseMinutes) {
            throw ApiException.validation("resolutionMinutes",
                    "The resolution target cannot be shorter than the first response target.");
        }
        if (thresholdPercent == null || thresholdPercent < 1 || thresholdPercent > 99) {
            throw ApiException.validation("escalationThresholdPercent", "The escalation threshold must be between 1 and 99 percent.");
        }
        return clean;
    }

    /** "incident / high" style text for messages. */
    public static String describe(String ticketType, String priority) {
        return ticketType.toLowerCase(Locale.ROOT).replace('_', ' ') + " / " + priority.toLowerCase(Locale.ROOT);
    }
}
