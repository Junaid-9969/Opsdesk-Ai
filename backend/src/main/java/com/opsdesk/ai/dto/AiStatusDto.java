package com.opsdesk.ai.dto;

import com.opsdesk.ai.AiFeature;
import com.opsdesk.ai.api.AiState;
import java.util.Map;

/**
 * What the UI needs to decide whether to offer AI assistance. Mirrors {@code AiStatus} in api.models.ts.
 *
 * @param message  human-readable explanation of the state; never contains secrets
 * @param features whether each feature can be used right now (switched on and a provider is available)
 */
public record AiStatusDto(AiState state, String provider, String model, String message,
                          Map<AiFeature, Boolean> features, Limits limits) {

    public record Limits(int perMinute, int perDay, long usedToday) {}
}
