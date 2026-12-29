package com.opsdesk.notifications.service;

import com.opsdesk.common.jdbc.Jdbc;
import com.opsdesk.notifications.dto.AppNotificationDto;
import com.opsdesk.notifications.plan.NotificationType;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** SQL for the {@code notifications} table. Everything is scoped by the owning user. */
@Repository
public class NotificationRepository {

    private final JdbcClient jdbc;

    public NotificationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** @return true when a new row was written, false when the same notification already existed for this person */
    public boolean insert(StoredNotification n, String dedupeKey) {
        return jdbc.sql("""
                        INSERT INTO notifications (id, user_id, type, title, body, ticket_id, dedupe_key, email_status, created_at)
                        VALUES (:id, :user, :type, :title, :body, :ticket, :key, 'NONE', :now)
                        ON CONFLICT (user_id, dedupe_key) DO NOTHING
                        """)
                .param("id", n.id())
                .param("user", n.userId())
                .param("type", n.type().name())
                .param("title", n.title())
                .param("body", n.body())
                .param("ticket", n.ticketId())
                .param("key", dedupeKey)
                .param("now", Jdbc.ts(n.createdAt()))
                .update() == 1;
    }

    public List<AppNotificationDto> list(UUID userId, boolean unreadOnly, int limit, long offset) {
        String where = unreadOnly ? " WHERE n.user_id = :user AND n.read_at IS NULL" : " WHERE n.user_id = :user";
        return jdbc.sql("""
                        SELECT n.id, n.type, n.title, n.body, n.ticket_id, t.ticket_number, n.read_at, n.created_at
                          FROM notifications n LEFT JOIN tickets t ON t.id = n.ticket_id
                        """ + where + " ORDER BY n.created_at DESC, n.id DESC LIMIT :limit OFFSET :offset")
                .param("user", userId)
                .param("limit", limit)
                .param("offset", offset)
                .query((rs, n) -> new AppNotificationDto(Jdbc.uuid(rs, "id"),
                        Jdbc.enumValue(rs, "type", NotificationType.class), rs.getString("title"), rs.getString("body"),
                        Jdbc.uuid(rs, "ticket_id"), rs.getString("ticket_number"), rs.getObject("read_at") != null,
                        Jdbc.instant(rs, "created_at")))
                .list();
    }

    public long count(UUID userId, boolean unreadOnly) {
        String sql = unreadOnly
                ? "SELECT count(*) FROM notifications WHERE user_id = :user AND read_at IS NULL"
                : "SELECT count(*) FROM notifications WHERE user_id = :user";
        return jdbc.sql(sql).param("user", userId).query(Long.class).single();
    }

    /** @return false when the notification does not exist or belongs to somebody else */
    public boolean markRead(UUID userId, UUID id, Instant now) {
        int updated = jdbc.sql("UPDATE notifications SET read_at = :now WHERE id = :id AND user_id = :user AND read_at IS NULL")
                .param("now", Jdbc.ts(now)).param("id", id).param("user", userId).update();
        if (updated > 0) {
            return true;
        }
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM notifications WHERE id = :id AND user_id = :user)")
                .param("id", id).param("user", userId).query(Boolean.class).single();
    }

    public int markAllRead(UUID userId, Instant now) {
        return jdbc.sql("UPDATE notifications SET read_at = :now WHERE user_id = :user AND read_at IS NULL")
                .param("now", Jdbc.ts(now)).param("user", userId).update();
    }

    public void setEmailStatus(UUID id, String status) {
        jdbc.sql("UPDATE notifications SET email_status = :status WHERE id = :id")
                .param("status", status).param("id", id).update();
    }

    /** Read notifications older than {@code readBefore} and any notification older than {@code anyBefore}. */
    public int deleteOld(Instant readBefore, Instant anyBefore) {
        return jdbc.sql("DELETE FROM notifications WHERE (read_at IS NOT NULL AND created_at < :read) OR created_at < :any")
                .param("read", Jdbc.ts(readBefore)).param("any", Jdbc.ts(anyBefore)).update();
    }
}
