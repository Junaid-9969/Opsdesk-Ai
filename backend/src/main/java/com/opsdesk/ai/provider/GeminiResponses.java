package com.opsdesk.ai.provider;

import java.util.List;
import java.util.Map;

/** Reads a Gemini {@code generateContent} answer (already decoded to maps and lists). */
final class GeminiResponses {

    private GeminiResponses() {}

    static AiCompletion parse(Map<?, ?> response) {
        if (response == null) {
            throw new AiProviderException("EMPTY", "The AI service returned an empty answer.", true, null);
        }
        if (response.get("promptFeedback") instanceof Map<?, ?> feedback && feedback.get("blockReason") != null) {
            throw new AiProviderException("BLOCKED", "The AI service declined to answer this request.", true, null);
        }
        StringBuilder text = new StringBuilder();
        if (response.get("candidates") instanceof List<?> candidates && !candidates.isEmpty()
                && candidates.get(0) instanceof Map<?, ?> first
                && first.get("content") instanceof Map<?, ?> content
                && content.get("parts") instanceof List<?> parts) {
            for (Object part : parts) {
                if (part instanceof Map<?, ?> map && map.get("text") instanceof String value) {
                    text.append(value);
                }
            }
        }
        if (text.toString().isBlank()) {
            throw new AiProviderException("EMPTY", "The AI service returned an empty answer.", true, null);
        }
        Integer in = null;
        Integer out = null;
        if (response.get("usageMetadata") instanceof Map<?, ?> usage) {
            in = usage.get("promptTokenCount") instanceof Number n ? n.intValue() : null;
            out = usage.get("candidatesTokenCount") instanceof Number n ? n.intValue() : null;
        }
        return new AiCompletion(text.toString().strip(), in, out);
    }
}
