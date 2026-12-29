package com.opsdesk.notifications.web;

import com.opsdesk.common.web.ApiPaths;
import com.opsdesk.common.web.PageResponse;
import com.opsdesk.notifications.dto.AppNotificationDto;
import com.opsdesk.notifications.dto.UnreadCountDto;
import com.opsdesk.notifications.service.NotificationQueryService;
import com.opsdesk.security.CurrentUser;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** A person's own notifications. Every signed-in user may call these; the user always comes from the session. */
@RestController
@RequestMapping(ApiPaths.BASE + "/notifications")
@Tag(name = "Notifications")
public class NotificationController {

    private final NotificationQueryService notifications;
    private final CurrentUser currentUser;

    public NotificationController(NotificationQueryService notifications, CurrentUser currentUser) {
        this.notifications = notifications;
        this.currentUser = currentUser;
    }

    @GetMapping
    public ResponseEntity<PageResponse<AppNotificationDto>> list(
            @RequestParam(defaultValue = "false") boolean unreadOnly,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return ResponseEntity.ok().header("Cache-Control", "no-store")
                .body(notifications.list(currentUser.requireId(), unreadOnly, page, size));
    }

    @GetMapping("/unread-count")
    public ResponseEntity<UnreadCountDto> unreadCount() {
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(notifications.unreadCount(currentUser.requireId()));
    }

    @PostMapping("/{id}/read")
    public ResponseEntity<Void> markRead(@PathVariable UUID id) {
        notifications.markRead(currentUser.requireId(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/read-all")
    public ResponseEntity<Void> markAllRead() {
        notifications.markAllRead(currentUser.requireId());
        return ResponseEntity.noContent().build();
    }
}
