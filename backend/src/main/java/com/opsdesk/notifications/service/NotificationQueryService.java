package com.opsdesk.notifications.service;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.web.PageParams;
import com.opsdesk.common.web.PageResponse;
import com.opsdesk.notifications.dto.AppNotificationDto;
import com.opsdesk.notifications.dto.UnreadCountDto;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What a signed-in person can do with their own notifications. Nothing here takes a user id from the request. */
@Service
public class NotificationQueryService {

    private static final Map<String, String> SORT = Map.of("createdAt", "n.created_at");

    private final NotificationRepository repository;
    private final Clock clock;

    public NotificationQueryService(NotificationRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<AppNotificationDto> list(UUID userId, boolean unreadOnly, Integer page, Integer size) {
        PageParams params = PageParams.parse(page, size, null, SORT, "createdAt", false);
        long total = repository.count(userId, unreadOnly);
        List<AppNotificationDto> content = total == 0 || params.offset() >= total
                ? List.of()
                : repository.list(userId, unreadOnly, params.size(), params.offset());
        return PageResponse.of(content, params.page(), params.size(), total);
    }

    @Transactional(readOnly = true)
    public UnreadCountDto unreadCount(UUID userId) {
        return new UnreadCountDto(repository.count(userId, true));
    }

    /** Somebody else's notification, or one that does not exist, is a 404: existence is not revealed. */
    @Transactional
    public void markRead(UUID userId, UUID id) {
        if (!repository.markRead(userId, id, clock.instant())) {
            throw ApiException.notFound("Notification");
        }
    }

    @Transactional
    public void markAllRead(UUID userId) {
        repository.markAllRead(userId, clock.instant());
    }
}
