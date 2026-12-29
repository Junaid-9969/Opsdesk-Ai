package com.opsdesk.ai.dto;

import com.opsdesk.ai.AiFeature;
import java.util.Map;

/**
 * The AI configuration page: the switches an administrator owns plus read-only facts about the server. The API key is
 * never part of this response. Mirrors {@code AiAdminConfig} in api.models.ts.
 *
 * @param model              model override stored in the database, null to use the server default
 * @param providerConfigured whether a usable provider is connected to this installation
 * @param provider           provider named by the server configuration, null when none
 * @param defaultModel       model named by the server configuration, null when none
 */
public record AiAdminConfigDto(boolean enabled, String model, boolean providerConfigured, String provider,
                               String defaultModel, boolean demoMode, Map<AiFeature, Boolean> features,
                               int perUserPerMinute, int perUserPerDay) {}
