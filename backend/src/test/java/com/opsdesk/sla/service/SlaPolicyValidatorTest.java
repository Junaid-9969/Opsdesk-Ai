package com.opsdesk.sla.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.error.ErrorCode;
import org.junit.jupiter.api.Test;

class SlaPolicyValidatorTest {

    private static String failingField(Integer firstResponse, Integer resolution, Integer threshold) {
        return failingField("Critical incidents", firstResponse, resolution, threshold);
    }

    private static String failingField(String name, Integer firstResponse, Integer resolution, Integer threshold) {
        ApiException error = assertThrows(ApiException.class,
                () -> SlaPolicyValidator.validate(name, firstResponse, resolution, threshold));
        assertEquals(ErrorCode.VALIDATION_FAILED, error.code());
        assertEquals(1, error.fieldErrors().size());
        return error.fieldErrors().get(0).field();
    }

    @Test
    void aValidPolicyReturnsTheCleanedName() {
        assertEquals("Critical incidents", SlaPolicyValidator.validate("  Critical \t incidents  ", 15, 240, 80));
    }

    @Test
    void theLimitsThemselvesAreAccepted() {
        assertDoesNotThrow(() -> SlaPolicyValidator.validate("ab", 1, 1, 1));
        assertDoesNotThrow(() -> SlaPolicyValidator.validate("a".repeat(120), 1, SlaPolicyValidator.MAX_MINUTES, 99));
        assertDoesNotThrow(() -> SlaPolicyValidator.validate("Same targets", 60, 60, 50));
    }

    @Test
    void theNameMustBeBetweenTwoAndOneHundredTwentyCharacters() {
        assertEquals("name", failingField(null, 15, 240, 80));
        assertEquals("name", failingField("   ", 15, 240, 80));
        assertEquals("name", failingField("x", 15, 240, 80));
        assertEquals("name", failingField("a".repeat(121), 15, 240, 80));
    }

    @Test
    void theFirstResponseTargetMustBePositiveAndBounded() {
        assertEquals("firstResponseMinutes", failingField(null, 240, 80));
        assertEquals("firstResponseMinutes", failingField(0, 240, 80));
        assertEquals("firstResponseMinutes", failingField(-5, 240, 80));
        assertEquals("firstResponseMinutes", failingField(SlaPolicyValidator.MAX_MINUTES + 1, SlaPolicyValidator.MAX_MINUTES, 80));
    }

    @Test
    void theResolutionTargetMustBePositiveBoundedAndNotShorterThanTheFirstResponse() {
        assertEquals("resolutionMinutes", failingField(15, null, 80));
        assertEquals("resolutionMinutes", failingField(15, 0, 80));
        assertEquals("resolutionMinutes", failingField(15, SlaPolicyValidator.MAX_MINUTES + 1, 80));
        assertEquals("resolutionMinutes", failingField(60, 59, 80));
    }

    @Test
    void theEscalationThresholdIsAPercentageBelowOneHundred() {
        assertEquals("escalationThresholdPercent", failingField(15, 240, null));
        assertEquals("escalationThresholdPercent", failingField(15, 240, 0));
        assertEquals("escalationThresholdPercent", failingField(15, 240, 100));
        assertEquals("escalationThresholdPercent", failingField(15, 240, -1));
    }

    @Test
    void describeReadsLikeAPhrase() {
        assertEquals("incident / high", SlaPolicyValidator.describe("INCIDENT", "HIGH"));
        assertEquals("service request / low", SlaPolicyValidator.describe("SERVICE_REQUEST", "LOW"));
    }
}
