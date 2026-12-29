package com.opsdesk.ai.api;

/** The current AI state, provider name and model. Never contains secrets. */
public record AiStatusSnapshot(AiState state, String provider, String model) {}
