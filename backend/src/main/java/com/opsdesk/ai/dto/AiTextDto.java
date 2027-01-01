package com.opsdesk.ai.dto;

/**
 * An AI-written suggestion. It is only ever shown to a person to read, edit and accept; nothing is saved or sent
 * because of it. Mirrors {@code AiText} in api.models.ts.
 *
 * @param demo true when the text is a labelled placeholder from the demo provider, not a model answer
 */
public record AiTextDto(String text, String provider, String model, boolean demo) {}
