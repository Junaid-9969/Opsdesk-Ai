package com.opsdesk.ai.provider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class GeminiResponsesTest {

    @Test
    void joinsTheTextPartsAndReadsTokenCounts() {
        Map<String, Object> answer = Map.of(
                "candidates", List.of(Map.of("content", Map.of("parts", List.of(Map.of("text", "Hello "), Map.of("text", "world"))))),
                "usageMetadata", Map.of("promptTokenCount", 12, "candidatesTokenCount", 3));
        AiCompletion done = GeminiResponses.parse(answer);
        assertEquals("Hello world", done.text());
        assertEquals(12, done.inputTokens());
        assertEquals(3, done.outputTokens());
    }

    @Test
    void anEmptyAnswerIsInvalidOutputNotSuccess() {
        AiProviderException ex = assertThrows(AiProviderException.class, () -> GeminiResponses.parse(Map.of()));
        assertEquals("EMPTY", ex.code());
        assertTrue(ex.invalidOutput());
        assertThrows(AiProviderException.class, () -> GeminiResponses.parse(null));
    }

    @Test
    void aBlockedPromptIsReported() {
        AiProviderException ex = assertThrows(AiProviderException.class,
                () -> GeminiResponses.parse(Map.of("promptFeedback", Map.of("blockReason", "SAFETY"))));
        assertEquals("BLOCKED", ex.code());
    }

    @Test
    void aCandidateWithoutTextIsInvalidOutput() {
        Map<String, Object> cut = Map.of("candidates", List.of(Map.of("finishReason", "MAX_TOKENS")));
        assertThrows(AiProviderException.class, () -> GeminiResponses.parse(cut));
    }
}
