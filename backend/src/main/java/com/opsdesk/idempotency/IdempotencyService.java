package com.opsdesk.idempotency;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.jdbc.Jdbc;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Duplicate-request protection for operations that create something (ticket creation, comment posting ...).
 *
 * <p>A client sends a random {@code Idempotency-Key} header with a POST. If the same user repeats the same operation
 * with the same key (a double click, a retry after a timeout), the service returns the resource created the first time
 * instead of creating a second one. Usage inside one {@code @Transactional} method:
 *
 * <pre>
 *   Optional&lt;UUID&gt; existing = idempotency.lockAndFind(userId, "TICKET_CREATE", key);
 *   if (existing.isPresent()) return loadTicket(existing.get());          // replay
 *   ... create the ticket ...
 *   idempotency.remember(userId, "TICKET_CREATE", key, ticket.getId(), now);
 * </pre>
 *
 * {@code lockAndFind} takes a transaction-scoped advisory lock, so two simultaneous duplicates are serialised and the
 * second one sees the first one's result.
 */
@Service
public class IdempotencyService {

    public static final String HEADER = "Idempotency-Key";
    private static final Pattern VALID_KEY = Pattern.compile("[A-Za-z0-9_.:\\-]{8,80}");

    private final JdbcClient jdbc;

    public IdempotencyService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Validates the header value; null (header absent) is allowed and means "no duplicate protection". */
    public static String validate(String headerValue) {
        if (headerValue == null || headerValue.isBlank()) {
            return null;
        }
        String key = headerValue.trim();
        if (!VALID_KEY.matcher(key).matches()) {
            throw ApiException.validation(HEADER, "Must be 8-80 characters: letters, digits, '-', '_', '.' or ':'.");
        }
        return key;
    }

    /** Must be called inside a transaction. */
    public Optional<UUID> lockAndFind(UUID userId, String operation, String key) {
        jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended(:scope, 0))")
                .param("scope", userId + ":" + operation + ":" + key)
                .query()
                .listOfRows();
        return jdbc.sql("""
                        SELECT resource_id FROM idempotency_keys
                         WHERE user_id = :user AND operation = :operation AND idempotency_key = :key
                        """)
                .param("user", userId)
                .param("operation", operation)
                .param("key", key)
                .query(UUID.class)
                .optional();
    }

    public void remember(UUID userId, String operation, String key, UUID resourceId, Instant now) {
        jdbc.sql("""
                        INSERT INTO idempotency_keys (id, user_id, idempotency_key, operation, resource_id, created_at)
                        VALUES (:id, :user, :key, :operation, :resource, :at)
                        ON CONFLICT (user_id, operation, idempotency_key) DO NOTHING
                        """)
                .param("id", UUID.randomUUID())
                .param("user", userId)
                .param("key", key)
                .param("operation", operation)
                .param("resource", resourceId)
                .param("at", Jdbc.ts(now))
                .update();
    }

    /** Housekeeping: keys are only useful for a short time. */
    public int deleteOlderThan(Instant cutoff) {
        return jdbc.sql("DELETE FROM idempotency_keys WHERE created_at < :cutoff")
                .param("cutoff", Jdbc.ts(cutoff))
                .update();
    }
}
