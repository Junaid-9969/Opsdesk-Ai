package com.opsdesk.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class KbRecommendationServiceTest {

    @Test
    void titleAndDescriptionAreJoinedAndTrimmed() {
        assertEquals("VPN drops\nEvery hour on the dot.", KbRecommendationService.combine("  VPN drops ", " Every hour on the dot.  "));
    }

    @Test
    void missingPartsAreTolerated() {
        assertEquals("Only a description", KbRecommendationService.combine(null, "Only a description"));
        assertEquals("Only a title", KbRecommendationService.combine("Only a title", null));
        assertEquals("", KbRecommendationService.combine(null, null));
        assertEquals("", KbRecommendationService.combine("   ", "  "));
    }

    @Test
    void theTextIsCutAtTheLimit() {
        String text = KbRecommendationService.combine("t", "x".repeat(KbRecommendationService.MAX_TEXT_CHARS * 2));
        assertEquals(KbRecommendationService.MAX_TEXT_CHARS, text.length());
        assertTrue(text.startsWith("t\nxxx"));
    }
}
