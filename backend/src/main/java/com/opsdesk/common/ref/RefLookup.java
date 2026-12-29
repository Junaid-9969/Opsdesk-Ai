package com.opsdesk.common.ref;

import com.opsdesk.common.jdbc.Jdbc;
import com.opsdesk.security.AppUser;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Resolves ids to display references in one query per kind. DTO assemblers collect all ids of a page first and
 * call this once, which avoids the N+1 query pattern.
 */
@Component
public class RefLookup {

    private final JdbcClient jdbc;

    public RefLookup(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * @param viewer decides whether e-mail addresses are included (staff and user administrators only);
     *               null (system context) never includes them
     */
    public Map<UUID, UserRef> users(Collection<UUID> ids, AppUser viewer) {
        Map<UUID, UserRef> result = new HashMap<>();
        if (Jdbc.isEmpty(ids)) {
            return result;
        }
        boolean withEmail = viewer != null && viewer.canSeeEmails();
        jdbc.sql("SELECT id, display_name, email FROM users WHERE id IN (:ids)")
                .param("ids", ids)
                .query((rs, rowNum) -> new UserRef(
                        Jdbc.uuid(rs, "id"), rs.getString("display_name"), withEmail ? rs.getString("email") : null))
                .list()
                .forEach(ref -> result.put(ref.id(), ref));
        return result;
    }

    public Map<UUID, TeamRef> teams(Collection<UUID> ids) {
        Map<UUID, TeamRef> result = new HashMap<>();
        if (Jdbc.isEmpty(ids)) {
            return result;
        }
        jdbc.sql("SELECT id, name FROM teams WHERE id IN (:ids)")
                .param("ids", ids)
                .query((rs, rowNum) -> new TeamRef(Jdbc.uuid(rs, "id"), rs.getString("name")))
                .list()
                .forEach(ref -> result.put(ref.id(), ref));
        return result;
    }

    public Map<UUID, CategoryRef> categories(Collection<UUID> ids) {
        Map<UUID, CategoryRef> result = new HashMap<>();
        if (Jdbc.isEmpty(ids)) {
            return result;
        }
        jdbc.sql("SELECT id, name FROM ticket_categories WHERE id IN (:ids)")
                .param("ids", ids)
                .query((rs, rowNum) -> new CategoryRef(Jdbc.uuid(rs, "id"), rs.getString("name")))
                .list()
                .forEach(ref -> result.put(ref.id(), ref));
        return result;
    }
}
