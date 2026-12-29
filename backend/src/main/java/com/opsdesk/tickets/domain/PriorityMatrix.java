package com.opsdesk.tickets.domain;

/**
 * Priority is derived from impact (how many people / how much business is affected) and urgency (how soon it must
 * be fixed), the classic ITIL matrix:
 *
 * <pre>
 *                 urgency LOW   urgency MEDIUM   urgency HIGH
 *   impact HIGH     MEDIUM         HIGH            CRITICAL
 *   impact MEDIUM   LOW            MEDIUM          HIGH
 *   impact LOW      LOW            LOW             MEDIUM
 * </pre>
 *
 * A requester only provides impact and urgency; staff may override the result with a reason (recorded in the
 * ticket history).
 */
public final class PriorityMatrix {

    private PriorityMatrix() {}

    public static Priority priorityFor(Level impact, Level urgency) {
        return switch (impact) {
            case HIGH -> switch (urgency) {
                case HIGH -> Priority.CRITICAL;
                case MEDIUM -> Priority.HIGH;
                case LOW -> Priority.MEDIUM;
            };
            case MEDIUM -> switch (urgency) {
                case HIGH -> Priority.HIGH;
                case MEDIUM -> Priority.MEDIUM;
                case LOW -> Priority.LOW;
            };
            case LOW -> switch (urgency) {
                case HIGH -> Priority.MEDIUM;
                case MEDIUM, LOW -> Priority.LOW;
            };
        };
    }
}
