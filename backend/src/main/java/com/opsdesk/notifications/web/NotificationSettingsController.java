package com.opsdesk.notifications.web;

import com.opsdesk.common.web.ApiPaths;
import com.opsdesk.notifications.dto.NotificationSettingDto;
import com.opsdesk.notifications.dto.UpdateNotificationSettingRequest;
import com.opsdesk.notifications.service.NotificationSettingsService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Administrators decide which channels are used for which kind of notification. */
@RestController
@RequestMapping(ApiPaths.BASE + "/admin/notification-settings")
@Tag(name = "Notifications")
@PreAuthorize("hasAuthority('SETTINGS_MANAGE')")
public class NotificationSettingsController {

    private final NotificationSettingsService settings;

    public NotificationSettingsController(NotificationSettingsService settings) {
        this.settings = settings;
    }

    @GetMapping
    public List<NotificationSettingDto> all() {
        return settings.all();
    }

    @PutMapping("/{eventType}")
    public NotificationSettingDto update(@PathVariable String eventType,
                                         @Valid @RequestBody UpdateNotificationSettingRequest request) {
        return settings.update(eventType, request);
    }
}
