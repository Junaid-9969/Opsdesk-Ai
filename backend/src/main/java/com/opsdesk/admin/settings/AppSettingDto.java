package com.opsdesk.admin.settings;

import com.opsdesk.settings.SettingDefinition;

/** {@code AppSetting} in api.models.ts. Settings never hold secrets, so values are returned as they are stored. */
public record AppSettingDto(String key, String value, SettingDefinition.Type type, SettingDefinition.Group group,
                            String description) {}
