package com.opsdesk.settings;

import static com.opsdesk.settings.SettingDefinition.Group.AI;
import static com.opsdesk.settings.SettingDefinition.Group.GENERAL;
import static com.opsdesk.settings.SettingDefinition.Group.WORKFLOW;

import com.opsdesk.common.error.ApiException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The catalogue of application settings: which keys exist, their type, range and default. Pure data and validation, no
 * database access, so it can be tested and reused anywhere. {@link AppSettingsService} reads and writes the values.
 *
 * <p>A new setting is added here and in {@link SettingKeys}; no migration is needed because a missing row means
 * "use the default".
 */
public final class SettingDefinitions {

    private static final Pattern MODEL_NAME = Pattern.compile("[A-Za-z0-9._:/\\-]{1,100}");
    private static final Pattern DISPLAY_NAME = Pattern.compile("[\\p{L}\\p{N} .,&'()\\-]{1,80}");

    private static final List<SettingDefinition> ALL = List.of(
            SettingDefinition.integer(SettingKeys.REOPEN_WINDOW_DAYS, WORKFLOW,
                    "Days after resolution during which the requester can reopen a ticket. 0 means requesters cannot reopen.",
                    7, 0, 90),
            SettingDefinition.integer(SettingKeys.AUTO_CLOSE_AFTER_DAYS, WORKFLOW,
                    "Resolved tickets are closed automatically after this many days. 0 turns automatic closing off.",
                    5, 0, 90),
            SettingDefinition.string(SettingKeys.ORGANIZATION_NAME, GENERAL,
                    "Organisation name shown in the application header and in notification e-mails.",
                    "OpsDesk", 80, DISPLAY_NAME),

            SettingDefinition.bool(SettingKeys.AI_ENABLED, AI, "Master switch for all AI features.", true),
            SettingDefinition.string(SettingKeys.AI_MODEL, AI,
                    "Model name override. Empty uses the server default (OPSDESK_AI_MODEL).", "", 100, MODEL_NAME),
            SettingDefinition.bool(SettingKeys.AI_FEATURE_TRIAGE, AI, "AI ticket triage suggestions.", true),
            SettingDefinition.bool(SettingKeys.AI_FEATURE_KB_RECOMMENDATIONS, AI, "AI knowledge-base recommendations.", true),
            SettingDefinition.bool(SettingKeys.AI_FEATURE_SUMMARY, AI, "AI incident summaries.", true),
            SettingDefinition.bool(SettingKeys.AI_FEATURE_SUGGEST_REPLY, AI, "AI suggested replies.", true),
            SettingDefinition.bool(SettingKeys.AI_FEATURE_NL_SEARCH, AI, "Natural-language ticket search.", true),
            SettingDefinition.bool(SettingKeys.AI_FEATURE_INSIGHTS, AI, "Recurring-incident insights.", true),
            SettingDefinition.integer(SettingKeys.AI_LIMIT_PER_MINUTE, AI, "AI requests per user per minute.", 10, 1, 120),
            SettingDefinition.integer(SettingKeys.AI_LIMIT_PER_DAY, AI, "AI requests per user per day.", 100, 1, 5000));

    private static final Map<String, SettingDefinition> BY_KEY = new LinkedHashMap<>();

    static {
        ALL.forEach(definition -> BY_KEY.put(definition.key(), definition));
    }

    private SettingDefinitions() {}

    /** Every setting, in display order. */
    public static List<SettingDefinition> all() {
        return ALL;
    }

    /** The settings an administrator may edit on the general settings page: everything except the AI group. */
    public static List<SettingDefinition> editable() {
        return ALL.stream().filter(definition -> definition.group() != AI).toList();
    }

    public static boolean exists(String key) {
        return BY_KEY.containsKey(key);
    }

    /** @throws ApiException NOT_FOUND for an unknown key */
    public static SettingDefinition get(String key) {
        SettingDefinition definition = BY_KEY.get(key);
        if (definition == null) {
            throw ApiException.notFound("Setting");
        }
        return definition;
    }
}
