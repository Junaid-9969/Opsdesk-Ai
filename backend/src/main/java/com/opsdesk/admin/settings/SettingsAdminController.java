package com.opsdesk.admin.settings;

import com.opsdesk.common.web.ApiPaths;
import com.opsdesk.security.CurrentUser;
import com.opsdesk.settings.AppSettingsService;
import com.opsdesk.settings.SettingDefinition;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Workflow and general settings. AI settings are deliberately not editable here: they have their own page and their own
 * permission (AI_CONFIGURE), and an unknown or AI key looks like any other missing resource.
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/admin/settings")
@Tag(name = "Admin: settings")
@PreAuthorize("hasAuthority('SETTINGS_MANAGE')")
public class SettingsAdminController {

    private final AppSettingsService settings;
    private final CurrentUser currentUser;

    public SettingsAdminController(AppSettingsService settings, CurrentUser currentUser) {
        this.settings = settings;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<AppSettingDto> list() {
        Map<String, String> values = settings.all();
        return settings.editableDefinitions().stream()
                .map(definition -> toDto(definition, values.get(definition.key())))
                .toList();
    }

    @PutMapping("/{key}")
    public AppSettingDto update(@PathVariable String key, @Valid @RequestBody UpdateSettingRequest request) {
        SettingDefinition definition = settings.editableDefinitions().stream()
                .filter(candidate -> candidate.key().equals(key))
                .findFirst()
                .orElseThrow(() -> com.opsdesk.common.error.ApiException.notFound("Setting"));
        settings.update(definition.key(), request.value(), currentUser.requireId());
        return toDto(definition, settings.get(definition.key()));
    }

    private static AppSettingDto toDto(SettingDefinition definition, String value) {
        return new AppSettingDto(definition.key(), value == null ? definition.defaultValue() : value, definition.type(),
                definition.group(), definition.description());
    }
}
