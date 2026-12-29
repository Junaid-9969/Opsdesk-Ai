package com.opsdesk.notifications.ws;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Which live connections each user has. Free of Spring and WebSocket types so that it can be unit-tested; the
 * connection type is whatever the caller stores. Safe for concurrent use.
 */
public final class SessionRegistry<S> {

    private final int maxPerUser;
    private final ConcurrentHashMap<UUID, Map<String, S>> byUser = new ConcurrentHashMap<>();

    public SessionRegistry(int maxPerUser) {
        if (maxPerUser < 1) {
            throw new IllegalArgumentException("maxPerUser must be at least 1");
        }
        this.maxPerUser = maxPerUser;
    }

    /** @return false when the user already has the maximum number of connections (nothing is added then) */
    public boolean add(UUID userId, String sessionId, S session) {
        boolean[] added = {false};
        byUser.compute(userId, (id, current) -> {
            Map<String, S> sessions = current == null ? new HashMap<>() : new HashMap<>(current);
            if (sessions.containsKey(sessionId) || sessions.size() < maxPerUser) {
                sessions.put(sessionId, session);
                added[0] = true;
            }
            return sessions.isEmpty() ? null : sessions;
        });
        return added[0];
    }

    public Optional<S> remove(UUID userId, String sessionId) {
        Object[] removed = {null};
        byUser.computeIfPresent(userId, (id, current) -> {
            Map<String, S> sessions = new HashMap<>(current);
            @SuppressWarnings("unchecked")
            S gone = sessions.remove(sessionId);
            removed[0] = gone;
            return sessions.isEmpty() ? null : sessions;
        });
        @SuppressWarnings("unchecked")
        S result = (S) removed[0];
        return Optional.ofNullable(result);
    }

    public List<S> sessionsOf(UUID userId) {
        Map<String, S> sessions = byUser.get(userId);
        return sessions == null ? List.of() : List.copyOf(sessions.values());
    }

    /** A copy: user -> session id -> session. Changes to the registry afterwards are not reflected. */
    public Map<UUID, Map<String, S>> snapshot() {
        Map<UUID, Map<String, S>> copy = new HashMap<>();
        byUser.forEach((id, sessions) -> copy.put(id, new HashMap<>(sessions)));
        return copy;
    }

    public int connectedUsers() {
        return byUser.size();
    }

    public int connectedSessions() {
        int total = 0;
        for (Map<String, S> sessions : new ArrayList<>(byUser.values())) {
            total += sessions.size();
        }
        return total;
    }
}
