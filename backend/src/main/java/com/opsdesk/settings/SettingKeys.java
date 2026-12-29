package com.opsdesk.settings;

/** Keys of the application settings (table app_settings). The definitions are in {@link AppSettingsService}. */
public final class SettingKeys {

    public static final String REOPEN_WINDOW_DAYS = "workflow.reopen_window_days";
    public static final String AUTO_CLOSE_AFTER_DAYS = "workflow.auto_close_after_days";
    public static final String ORGANIZATION_NAME = "general.organization_name";

    public static final String AI_ENABLED = "ai.enabled";
    public static final String AI_MODEL = "ai.model";
    public static final String AI_FEATURE_TRIAGE = "ai.feature.triage";
    public static final String AI_FEATURE_KB_RECOMMENDATIONS = "ai.feature.kb_recommendations";
    public static final String AI_FEATURE_SUMMARY = "ai.feature.summary";
    public static final String AI_FEATURE_SUGGEST_REPLY = "ai.feature.suggest_reply";
    public static final String AI_FEATURE_NL_SEARCH = "ai.feature.nl_search";
    public static final String AI_FEATURE_INSIGHTS = "ai.feature.insights";
    public static final String AI_LIMIT_PER_MINUTE = "ai.limit.per_minute";
    public static final String AI_LIMIT_PER_DAY = "ai.limit.per_day";

    private SettingKeys() {}
}
