package com.opsdesk.ai.provider;

/** The model's answer and, when the provider reports them, the token counts. */
public record AiCompletion(String text, Integer inputTokens, Integer outputTokens) {}
