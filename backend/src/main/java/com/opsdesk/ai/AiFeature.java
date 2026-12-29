package com.opsdesk.ai;

import com.opsdesk.settings.SettingKeys;

/** The AI-assisted capabilities an administrator can switch on and off one by one. */
public enum AiFeature {
    TRIAGE(SettingKeys.AI_FEATURE_TRIAGE),
    KB_RECOMMENDATIONS(SettingKeys.AI_FEATURE_KB_RECOMMENDATIONS),
    SUMMARY(SettingKeys.AI_FEATURE_SUMMARY),
    SUGGEST_REPLY(SettingKeys.AI_FEATURE_SUGGEST_REPLY),
    NL_SEARCH(SettingKeys.AI_FEATURE_NL_SEARCH),
    INSIGHTS(SettingKeys.AI_FEATURE_INSIGHTS);

    private final String settingKey;

    AiFeature(String settingKey) {
        this.settingKey = settingKey;
    }

    /** The key in app_settings that holds this feature's on/off switch. */
    public String settingKey() {
        return settingKey;
    }
}
