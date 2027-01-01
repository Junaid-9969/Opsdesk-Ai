package com.opsdesk.ai.service;

import com.opsdesk.ai.AiFeature;
import com.opsdesk.ai.api.AiState;
import com.opsdesk.ai.api.AiStatusReader;
import com.opsdesk.ai.api.AiStatusSnapshot;
import com.opsdesk.ai.dto.AiAdminConfigDto;
import com.opsdesk.ai.dto.AiAdminConfigUpdate;
import com.opsdesk.ai.dto.AiStatusDto;
import com.opsdesk.ai.provider.AiProvider;
import com.opsdesk.ai.provider.AiProviderRegistry;
import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.jdbc.Jdbc;
import com.opsdesk.config.OpsDeskProperties;
import com.opsdesk.settings.AppSettingsService;
import com.opsdesk.settings.SettingKeys;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The single place that decides whether AI assistance is available, and tells everybody else the truth about it.
 *
 * <p>The state is {@code CONFIGURED} when a provider and its key are set on the server and an administrator has AI
 * switched on, {@code DISABLED} when an administrator switched it off, {@code DEMO} for the labelled demo provider and
 * {@code UNAVAILABLE} when nothing is configured. Nothing is simulated except in the labelled demo mode. Features that
 * do not need a language model (knowledge-base search, recurring-problem statistics) work regardless.
 */
@Service
public class AiAvailabilityService implements AiStatusReader {

    static final String UNAVAILABLE_MESSAGE = "No AI provider is connected to this installation, so AI-generated "
            + "suggestions are not available. Set OPSDESK_AI_PROVIDER and OPSDESK_AI_API_KEY on the server to connect "
            + "one. Knowledge-base suggestions use keyword search instead and every other feature works normally.";
    static final String CONFIGURED_MESSAGE = "AI assistance is on. Suggestions are drafts for a person to check; "
            + "nothing is changed automatically.";
    static final String DEMO_MESSAGE = "Demo mode: the AI answers are labelled placeholders, not produced by a model.";

    /** The features that have a working implementation behind them (the others still answer 503). */
    static final Set<AiFeature> IMPLEMENTED = EnumSet.of(AiFeature.SUMMARY, AiFeature.SUGGEST_REPLY);
    static final String DISABLED_MESSAGE = "AI assistance has been switched off by an administrator "
            + "(Administration, AI configuration).";

    private final AppSettingsService settings;
    private final AiProviderRegistry providers;
    private final OpsDeskProperties properties;
    private final JdbcClient jdbc;
    private final Clock clock;

    public AiAvailabilityService(AppSettingsService settings, AiProviderRegistry providers, OpsDeskProperties properties,
                                 JdbcClient jdbc, Clock clock) {
        this.settings = settings;
        this.providers = providers;
        this.properties = properties;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** The current state: DISABLED by an administrator, else by whether the server has a working provider. */
    public AiState state() {
        if (!settings.getBoolean(SettingKeys.AI_ENABLED)) {
            return AiState.DISABLED;
        }
        Optional<AiProvider> provider = providers.active();
        if (provider.isEmpty()) {
            return AiState.UNAVAILABLE;
        }
        return provider.get().isDemo() ? AiState.DEMO : AiState.CONFIGURED;
    }

    @Override
    public AiStatusSnapshot snapshot() {
        AiState state = state();
        return providers.active().filter(p -> state == AiState.CONFIGURED || state == AiState.DEMO)
                .map(p -> new AiStatusSnapshot(state, p.name(), effectiveModel(p)))
                .orElseGet(() -> new AiStatusSnapshot(state, null, null));
    }

    private String effectiveModel(AiProvider provider) {
        String chosen = settings.get(SettingKeys.AI_MODEL);
        if (chosen != null && !chosen.isBlank()) {
            return chosen.trim();
        }
        OpsDeskProperties.Ai ai = properties.ai();
        if (ai != null && ai.model() != null && !ai.model().isBlank()) {
            return ai.model().trim();
        }
        return provider.defaultModel();
    }

    /** Message for the "AI is not available" error of the generative endpoints. */
    public String unavailableMessage() {
        return switch (state()) {
            case DISABLED -> DISABLED_MESSAGE;
            case CONFIGURED -> CONFIGURED_MESSAGE;
            case DEMO -> DEMO_MESSAGE;
            case UNAVAILABLE -> UNAVAILABLE_MESSAGE;
        };
    }

    /** Throws the 503 every generative endpoint answers with while no provider is available. */
    public ApiException unavailable() {
        return ApiException.aiUnavailable(unavailableMessage());
    }

    @Transactional(readOnly = true)
    public AiStatusDto status(UUID userId) {
        AiStatusSnapshot snapshot = snapshot();
        AiState state = snapshot.state();
        boolean live = state == AiState.CONFIGURED || state == AiState.DEMO;
        Map<AiFeature, Boolean> usable = new EnumMap<>(AiFeature.class);
        for (AiFeature feature : AiFeature.values()) {
            usable.put(feature, live && IMPLEMENTED.contains(feature) && settings.getBoolean(feature.settingKey()));
        }
        return new AiStatusDto(state, snapshot.provider(), snapshot.model(), unavailableMessage(), usable,
                new AiStatusDto.Limits(settings.getInt(SettingKeys.AI_LIMIT_PER_MINUTE),
                        settings.getInt(SettingKeys.AI_LIMIT_PER_DAY), usedToday(userId)));
    }

    @Transactional(readOnly = true)
    public AiAdminConfigDto config() {
        Map<AiFeature, Boolean> flags = new EnumMap<>(AiFeature.class);
        for (AiFeature feature : AiFeature.values()) {
            flags.put(feature, settings.getBoolean(feature.settingKey()));
        }
        String model = settings.get(SettingKeys.AI_MODEL);
        OpsDeskProperties.Ai ai = properties.ai();
        Optional<AiProvider> provider = providers.active();
        return new AiAdminConfigDto(settings.getBoolean(SettingKeys.AI_ENABLED), model.isBlank() ? null : model,
                provider.isPresent(), provider.map(AiProvider::name).orElse(blankToNull(ai == null ? null : ai.provider(), "none")),
                provider.map(AiProvider::defaultModel).filter(m -> ai == null || ai.model() == null || ai.model().isBlank())
                        .orElse(blankToNull(ai == null ? null : ai.model(), null)),
                provider.map(AiProvider::isDemo).orElse(false), flags, settings.getInt(SettingKeys.AI_LIMIT_PER_MINUTE), settings.getInt(SettingKeys.AI_LIMIT_PER_DAY));
    }

    /** Stores the administrator's choices (each change is audited by the settings service) and returns the result. */
    @Transactional
    public AiAdminConfigDto update(AiAdminConfigUpdate update, UUID actorId) {
        for (AiFeature feature : AiFeature.values()) {
            if (update.features().get(feature) == null) {
                throw ApiException.validation("features", "Every feature needs an on/off value; missing: " + feature + ".");
            }
        }
        settings.update(SettingKeys.AI_ENABLED, String.valueOf(update.enabled()), actorId);
        settings.update(SettingKeys.AI_MODEL, update.model() == null ? "" : update.model().trim(), actorId);
        for (AiFeature feature : AiFeature.values()) {
            settings.update(feature.settingKey(), String.valueOf(update.features().get(feature)), actorId);
        }
        settings.update(SettingKeys.AI_LIMIT_PER_MINUTE, String.valueOf(update.perUserPerMinute()), actorId);
        settings.update(SettingKeys.AI_LIMIT_PER_DAY, String.valueOf(update.perUserPerDay()), actorId);
        return config();
    }

    /** Provider calls this user has made since midnight UTC (rate-limited and unavailable attempts do not count). */
    long usedToday(UUID userId) {
        Instant since = clock.instant().truncatedTo(ChronoUnit.DAYS);
        return jdbc.sql("""
                        SELECT count(*) FROM ai_usage
                         WHERE user_id = :user AND created_at >= :since
                           AND outcome NOT IN ('RATE_LIMITED', 'UNAVAILABLE')
                        """)
                .param("user", userId)
                .param("since", Jdbc.ts(since))
                .query(Long.class)
                .single();
    }

    private static String blankToNull(String value, String alsoNull) {
        if (value == null || value.isBlank() || value.equalsIgnoreCase(alsoNull)) {
            return null;
        }
        return value.trim();
    }
}
