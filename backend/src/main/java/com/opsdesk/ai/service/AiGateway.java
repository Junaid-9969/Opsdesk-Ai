package com.opsdesk.ai.service;

import com.opsdesk.ai.AiFeature;
import com.opsdesk.ai.api.AiState;
import com.opsdesk.ai.provider.AiCompletion;
import com.opsdesk.ai.provider.AiProvider;
import com.opsdesk.ai.provider.AiProviderException;
import com.opsdesk.ai.provider.AiProviderRegistry;
import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.jdbc.Jdbc;
import com.opsdesk.config.OpsDeskProperties;
import com.opsdesk.settings.AppSettingsService;
import com.opsdesk.settings.SettingKeys;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * The only door to a language model. It checks that AI is on and the feature is switched on, applies the per-user
 * limits, shortens an over-long prompt, calls the provider and records one usage row (metadata only: never the prompt,
 * the answer or any ticket text). Deliberately not transactional: the usage row must survive a failed call and no
 * database transaction may stay open while the provider is slow.
 */
@Service
public class AiGateway {

    /** A finished call: the text, who produced it and with which model. */
    public record Result(String text, String provider, String model, boolean demo) {}

    private static final String OUTCOMES_THAT_COUNT = "('SUCCESS', 'PROVIDER_ERROR', 'INVALID_OUTPUT')";

    private final AiAvailabilityService availability;
    private final AiProviderRegistry providers;
    private final AppSettingsService settings;
    private final OpsDeskProperties properties;
    private final JdbcClient jdbc;
    private final Clock clock;

    public AiGateway(AiAvailabilityService availability, AiProviderRegistry providers, AppSettingsService settings,
                     OpsDeskProperties properties, JdbcClient jdbc, Clock clock) {
        this.availability = availability;
        this.providers = providers;
        this.settings = settings;
        this.properties = properties;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public Result generate(AiFeature feature, UUID userId, String systemInstruction, String prompt) {
        AiState state = availability.state();
        AiProvider provider = providers.active().orElse(null);
        if ((state != AiState.CONFIGURED && state != AiState.DEMO) || provider == null) {
            record(userId, feature, null, null, "UNAVAILABLE", null, 0, prompt.length(), 0, null, null);
            throw availability.unavailable();
        }
        if (!settings.getBoolean(feature.settingKey())) {
            record(userId, feature, provider.name(), null, "UNAVAILABLE", "FEATURE_OFF", 0, prompt.length(), 0, null, null);
            throw ApiException.aiUnavailable("This AI feature has been switched off by an administrator "
                    + "(Administration, AI configuration).");
        }
        String model = modelFor(provider);
        enforceLimits(userId, feature, provider.name(), model);

        OpsDeskProperties.Ai ai = properties.ai();
        int limit = ai.maxPromptChars() > 0 ? ai.maxPromptChars() : 12_000;
        String safePrompt = prompt.length() > limit ? prompt.substring(0, limit) + "\n[The text was shortened.]" : prompt;
        int maxTokens = ai.maxOutputTokens() > 0 ? ai.maxOutputTokens() : 1024;

        long started = System.nanoTime();
        try {
            AiCompletion done = provider.complete(model, systemInstruction, safePrompt, maxTokens, ai.temperature());
            record(userId, feature, provider.name(), model, "SUCCESS", null, millisSince(started), safePrompt.length(),
                    done.text().length(), done.inputTokens(), done.outputTokens());
            return new Result(done.text(), provider.name(), model, provider.isDemo());
        } catch (AiProviderException ex) {
            record(userId, feature, provider.name(), model, ex.invalidOutput() ? "INVALID_OUTPUT" : "PROVIDER_ERROR",
                    ex.code(), millisSince(started), safePrompt.length(), 0, null, null);
            throw ApiException.aiProviderError(ex.getMessage());
        } catch (RuntimeException ex) {
            record(userId, feature, provider.name(), model, "PROVIDER_ERROR", "UNEXPECTED", millisSince(started),
                    safePrompt.length(), 0, null, null);
            throw ApiException.aiProviderError("The AI service failed unexpectedly. Try again later.");
        }
    }

    /** The administrator's model choice, else the server's, else the provider's own default. */
    String modelFor(AiProvider provider) {
        String chosen = settings.get(SettingKeys.AI_MODEL);
        if (chosen != null && !chosen.isBlank()) {
            return chosen.trim();
        }
        String configured = properties.ai().model();
        if (configured != null && !configured.isBlank()) {
            return configured.trim();
        }
        return provider.defaultModel();
    }

    private void enforceLimits(UUID userId, AiFeature feature, String provider, String model) {
        Instant now = clock.instant();
        long lastMinute = count(userId, now.minus(1, ChronoUnit.MINUTES));
        if (lastMinute >= settings.getInt(SettingKeys.AI_LIMIT_PER_MINUTE)) {
            record(userId, feature, provider, model, "RATE_LIMITED", "PER_MINUTE", 0, 0, 0, null, null);
            throw ApiException.rateLimited("You have used the AI assistant a lot in the last minute. Wait a moment and try again.", 60);
        }
        long today = count(userId, now.truncatedTo(ChronoUnit.DAYS));
        if (today >= settings.getInt(SettingKeys.AI_LIMIT_PER_DAY)) {
            record(userId, feature, provider, model, "RATE_LIMITED", "PER_DAY", 0, 0, 0, null, null);
            throw ApiException.rateLimited("You have reached today's limit for AI suggestions. It resets at midnight UTC.", 3600);
        }
    }

    private long count(UUID userId, Instant since) {
        return jdbc.sql("SELECT count(*) FROM ai_usage WHERE user_id = :user AND created_at >= :since AND outcome IN "
                        + OUTCOMES_THAT_COUNT)
                .param("user", userId)
                .param("since", Jdbc.ts(since))
                .query(Long.class)
                .single();
    }

    private void record(UUID userId, AiFeature feature, String provider, String model, String outcome, String errorCode,
                        long latencyMs, int promptChars, int responseChars, Integer inputTokens, Integer outputTokens) {
        jdbc.sql("""
                        INSERT INTO ai_usage (id, user_id, feature, provider, model, outcome, error_code, latency_ms,
                                              prompt_chars, response_chars, input_tokens, output_tokens, created_at)
                        VALUES (:id, :user, :feature, :provider, :model, :outcome, :error, :latency, :prompt, :response,
                                :inTokens, :outTokens, :at)
                        """)
                .param("id", UUID.randomUUID())
                .param("user", userId)
                .param("feature", feature.name())
                .param("provider", provider)
                .param("model", model)
                .param("outcome", outcome)
                .param("error", errorCode)
                .param("latency", (int) Math.min(latencyMs, Integer.MAX_VALUE))
                .param("prompt", promptChars)
                .param("response", responseChars)
                .param("inTokens", inputTokens)
                .param("outTokens", outputTokens)
                .param("at", Jdbc.ts(clock.instant()))
                .update();
    }

    private static long millisSince(long startedNanos) {
        return (System.nanoTime() - startedNanos) / 1_000_000L;
    }
}
