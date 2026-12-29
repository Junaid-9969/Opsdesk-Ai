package com.opsdesk.auth;

import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.stereotype.Component;

/**
 * Ends sessions of a user on the server (they are stored in PostgreSQL, so this works across all instances).
 * Used after a password change or reset, and when an administrator disables an account. (Disabled accounts and changed
 * permissions are also caught by the per-request refresh, so this is about making the sign-out immediate and complete.)
 */
@Component
public class SessionRevoker {

    private final ObjectProvider<FindByIndexNameSessionRepository<?>> sessions;

    public SessionRevoker(ObjectProvider<FindByIndexNameSessionRepository<?>> sessions) {
        this.sessions = sessions;
    }

    /** Ends every session of the user. */
    public void revokeAll(UUID userId) {
        revokeAllExcept(userId, null);
    }

    /** Ends every session of the user except the one with the given session id (the current one). */
    public void revokeAllExcept(UUID userId, String keepSessionId) {
        sessions.ifAvailable(repository -> repository.findByPrincipalName(userId.toString()).keySet().stream()
                .filter(sessionId -> !sessionId.equals(keepSessionId))
                .toList()
                .forEach(repository::deleteById));
    }
}
