package com.opsdesk.settings;

import com.opsdesk.audit.AuditAction;
import com.opsdesk.audit.AuditEntityType;
import com.opsdesk.audit.AuditService;
import com.opsdesk.common.jdbc.Jdbc;
import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Typed access to the application settings that administrators may change at run time.
 * Values are read from the database on every call (a primary-key lookup on a tiny table), so a change made on one
 * backend instance is visible on all of them immediately; a missing row means "use the definition's default".
 */
@Service
public class AppSettingsService {

    private final JdbcClient jdbc;
    private final AuditService audit;
    private final Clock clock;

    public AppSettingsService(JdbcClient jdbc, AuditService audit, Clock clock) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.clock = clock;
    }

    /** All definitions an administrator may edit on the settings page (everything except the AI group). */
    public List<SettingDefinition> editableDefinitions() {
        return SettingDefinitions.editable();
    }

    public SettingDefinition definition(String key) {
        return SettingDefinitions.get(key);
    }

    /** The stored value, or the definition's default when nothing is stored. */
    public String get(String key) {
        SettingDefinition definition = definition(key);
        Optional<String> stored = jdbc.sql("SELECT setting_value FROM app_settings WHERE setting_key = :key")
                .param("key", key)
                .query(String.class)
                .optional();
        return stored.orElse(definition.defaultValue());
    }

    public int getInt(String key) {
        String value = get(key);
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ex) {
            return Integer.parseInt(definition(key).defaultValue());
        }
    }

    public boolean getBoolean(String key) {
        return Boolean.parseBoolean(get(key));
    }

    /** Every setting with its effective value, in one query. */
    public Map<String, String> all() {
        Map<String, String> values = new HashMap<>();
        SettingDefinitions.all().forEach(definition -> values.put(definition.key(), definition.defaultValue()));
        jdbc.sql("SELECT setting_key, setting_value FROM app_settings")
                .query((rs, rowNum) -> Map.entry(rs.getString("setting_key"), rs.getString("setting_value")))
                .list()
                .forEach(entry -> {
                    if (SettingDefinitions.exists(entry.getKey())) {
                        values.put(entry.getKey(), entry.getValue());
                    }
                });
        return values;
    }

    /**
     * Validates and stores a new value, and audits the change (old and new value; settings never hold secrets).
     * A value equal to the current one is a no-op.
     */
    @Transactional
    public void update(String key, String rawValue, UUID actorId) {
        SettingDefinition definition = definition(key);
        String value = definition.normalize(rawValue);
        String previous = get(key);
        if (previous.equals(value)) {
            return;
        }
        jdbc.sql("""
                        INSERT INTO app_settings (setting_key, setting_value, updated_at, updated_by)
                        VALUES (:key, :value, :at, :by)
                        ON CONFLICT (setting_key) DO UPDATE
                           SET setting_value = EXCLUDED.setting_value, updated_at = EXCLUDED.updated_at,
                               updated_by = EXCLUDED.updated_by
                        """)
                .param("key", key)
                .param("value", value)
                .param("at", Jdbc.ts(clock.instant()))
                .param("by", actorId)
                .update();
        audit.record(AuditAction.SETTING_CHANGED, AuditEntityType.SETTING, key,
                "Setting '" + key + "' changed", Map.of("key", key, "from", previous, "to", value));
    }
}
