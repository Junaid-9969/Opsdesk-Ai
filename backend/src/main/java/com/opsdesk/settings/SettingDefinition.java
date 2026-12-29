package com.opsdesk.settings;

import com.opsdesk.common.error.ApiException;
import java.util.regex.Pattern;

/**
 * Type, range and documentation of one application setting. The database (table app_settings) stores only the
 * current value; everything else is defined here, so a new setting needs no migration (the default applies until an
 * administrator changes it).
 */
public record SettingDefinition(
        String key,
        Type type,
        Group group,
        String description,
        String defaultValue,
        Integer min,
        Integer max,
        Pattern pattern) {

    public enum Type { BOOLEAN, INTEGER, STRING }

    /** WORKFLOW and GENERAL appear on the administrator's settings page; AI settings have their own page. */
    public enum Group { WORKFLOW, GENERAL, AI }

    static SettingDefinition bool(String key, Group group, String description, boolean defaultValue) {
        return new SettingDefinition(key, Type.BOOLEAN, group, description, String.valueOf(defaultValue), null, null, null);
    }

    static SettingDefinition integer(String key, Group group, String description, int defaultValue, int min, int max) {
        return new SettingDefinition(key, Type.INTEGER, group, description, String.valueOf(defaultValue), min, max, null);
    }

    static SettingDefinition string(String key, Group group, String description, String defaultValue, int maxLength,
                                    Pattern pattern) {
        return new SettingDefinition(key, Type.STRING, group, description, defaultValue, 0, maxLength, pattern);
    }

    /**
     * Validates and normalises a proposed value.
     *
     * @return the value to store
     * @throws ApiException VALIDATION_FAILED when the value does not fit the type or range
     */
    public String normalize(String raw) {
        String value = raw == null ? "" : raw.trim();
        switch (type) {
            case BOOLEAN -> {
                if (!value.equals("true") && !value.equals("false")) {
                    throw ApiException.validation("value", "Must be true or false.");
                }
                return value;
            }
            case INTEGER -> {
                int number;
                try {
                    number = Integer.parseInt(value);
                } catch (NumberFormatException ex) {
                    throw ApiException.validation("value", "Must be a whole number.");
                }
                if (number < min || number > max) {
                    throw ApiException.validation("value", "Must be between " + min + " and " + max + ".");
                }
                return String.valueOf(number);
            }
            default -> {
                if (value.length() > max) {
                    throw ApiException.validation("value", "Must be at most " + max + " characters.");
                }
                if (pattern != null && !value.isEmpty() && !pattern.matcher(value).matches()) {
                    throw ApiException.validation("value", "Contains characters that are not allowed.");
                }
                return value;
            }
        }
    }
}
