package com.opsdesk.tickets.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class PriorityMatrixTest {

    @Test
    void highImpactAndHighUrgencyIsCritical() {
        assertEquals(Priority.CRITICAL, PriorityMatrix.priorityFor(Level.HIGH, Level.HIGH));
    }

    @Test
    void lowImpactAndLowUrgencyIsLow() {
        assertEquals(Priority.LOW, PriorityMatrix.priorityFor(Level.LOW, Level.LOW));
    }

    @Test
    void matchesTheDocumentedMatrix() {
        Priority[][] expected = {
                // urgency: LOW, MEDIUM, HIGH
                {Priority.LOW, Priority.LOW, Priority.MEDIUM},        // impact LOW
                {Priority.LOW, Priority.MEDIUM, Priority.HIGH},       // impact MEDIUM
                {Priority.MEDIUM, Priority.HIGH, Priority.CRITICAL},  // impact HIGH
        };
        for (Level impact : Level.values()) {
            for (Level urgency : Level.values()) {
                assertEquals(expected[impact.ordinal()][urgency.ordinal()], PriorityMatrix.priorityFor(impact, urgency),
                        "impact " + impact + " / urgency " + urgency);
            }
        }
    }

    @Test
    void swappingImpactAndUrgencyNeverChangesThePriority() {
        // the documented ITIL matrix is symmetric
        for (Level a : Level.values()) {
            for (Level b : Level.values()) {
                assertEquals(PriorityMatrix.priorityFor(a, b), PriorityMatrix.priorityFor(b, a));
            }
        }
    }

    @Test
    void priorityRankOrdersCriticalFirst() {
        assertEquals(0, Priority.CRITICAL.rank());
        assertEquals(3, Priority.LOW.rank());
    }
}
