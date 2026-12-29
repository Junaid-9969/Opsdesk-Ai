package com.opsdesk.security;

import com.opsdesk.common.jdbc.Jdbc;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Builds an {@link AppUser} from the database: the user row plus roles, directly granted permissions and
 * team memberships, in two round trips. Used at login and once per request, so permission changes never
 * wait for a session to expire.
 */
@Component
public class AuthenticatedUserLoader {

    private static final Logger log = LoggerFactory.getLogger(AuthenticatedUserLoader.class);

    private static final String ACCESS_ROWS = """
            SELECT 'R' AS kind, role AS a, NULL AS b FROM user_roles WHERE user_id = :id
            UNION ALL
            SELECT 'P', permission, NULL FROM user_permissions WHERE user_id = :id
            UNION ALL
            SELECT 'T', tm.team_id::text, tm.team_role
              FROM team_memberships tm JOIN teams t ON t.id = tm.team_id AND t.active
             WHERE tm.user_id = :id
            """;

    private record UserRow(UUID id, String email, String displayName, String passwordHash, boolean active,
                           boolean mustChangePassword) {}

    private final JdbcClient jdbc;

    public AuthenticatedUserLoader(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** For login. The returned user carries the password hash so that Spring Security can verify it. */
    public Optional<AppUser> loadByEmail(String normalizedEmail) {
        return jdbc.sql("""
                        SELECT id, email, display_name, password_hash, status, must_change_password
                          FROM users WHERE lower(email) = :email
                        """)
                .param("email", normalizedEmail)
                .query((rs, rowNum) -> new UserRow(
                        Jdbc.uuid(rs, "id"), rs.getString("email"), rs.getString("display_name"),
                        rs.getString("password_hash"), "ACTIVE".equals(rs.getString("status")),
                        rs.getBoolean("must_change_password")))
                .optional()
                .map(this::assemble);
    }

    /** For every request after login. */
    public Optional<AppUser> loadById(UUID id) {
        return jdbc.sql("""
                        SELECT id, email, display_name, password_hash, status, must_change_password
                          FROM users WHERE id = :id
                        """)
                .param("id", id)
                .query((rs, rowNum) -> new UserRow(
                        Jdbc.uuid(rs, "id"), rs.getString("email"), rs.getString("display_name"),
                        null, "ACTIVE".equals(rs.getString("status")),
                        rs.getBoolean("must_change_password")))
                .optional()
                .map(this::assemble);
    }

    private AppUser assemble(UserRow row) {
        List<Role> roles = new ArrayList<>();
        List<Permission> extra = new ArrayList<>();
        List<UUID> memberTeams = new ArrayList<>();
        List<UUID> ledTeams = new ArrayList<>();

        jdbc.sql(ACCESS_ROWS)
                .param("id", row.id())
                .query((rs, rowNum) -> new String[] {rs.getString("kind"), rs.getString("a"), rs.getString("b")})
                .list()
                .forEach(cols -> {
                    switch (cols[0]) {
                        case "R" -> parse(Role.class, cols[1]).ifPresent(roles::add);
                        case "P" -> parse(Permission.class, cols[1]).ifPresent(extra::add);
                        case "T" -> {
                            UUID teamId = UUID.fromString(cols[1]);
                            memberTeams.add(teamId);
                            if ("LEAD".equals(cols[2])) {
                                ledTeams.add(teamId);
                            }
                        }
                        default -> { }
                    }
                });

        return new AppUser(row.id(), row.email(), row.displayName(), row.passwordHash(), row.active(),
                row.mustChangePassword(), roles, extra, memberTeams, ledTeams);
    }

    private static <E extends Enum<E>> Optional<E> parse(Class<E> type, String value) {
        try {
            return Optional.of(Enum.valueOf(type, value));
        } catch (IllegalArgumentException ex) {
            // A value written by a newer or older version of the application: ignore it rather than lock the user out.
            log.warn("Ignoring unknown {} value '{}' in the database", type.getSimpleName(), value);
            return Optional.empty();
        }
    }
}
