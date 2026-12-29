package com.opsdesk.testsupport;

import com.opsdesk.common.jdbc.Jdbc;
import com.opsdesk.security.Permission;
import com.opsdesk.security.Role;
import com.opsdesk.teams.TeamRole;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Creates users, teams and memberships straight in the database for integration tests, and resets the mutable tables
 * between tests. Everything it creates is a normal row: tests then drive the application through its HTTP API.
 */
public final class TestData {

    /** The password of every user created by {@link #user}. Meets the password policy. */
    public static final String PASSWORD = "Str0ng-Passw0rd!";

    /** Reference data inserted by migration V2. */
    public static final UUID DEFAULT_TEAM_ID = UUID.fromString("10000000-0000-4000-8000-000000000001");
    public static final UUID DEFAULT_CALENDAR_ID = UUID.fromString("20000000-0000-4000-8000-000000000001");
    public static final UUID DEFAULT_CATEGORY_ID = UUID.fromString("30000000-0000-4000-8000-000000000001");

    private final JdbcClient jdbc;
    private final PasswordEncoder encoder;

    public TestData(JdbcClient jdbc, PasswordEncoder encoder) {
        this.jdbc = jdbc;
        this.encoder = encoder;
    }

    /**
     * Empties everything a test can create and keeps the reference data of migration V2 (default team, category,
     * business calendar, SLA policies, notification settings). Teams and categories that tests create themselves are
     * removed as well; stored settings are removed so that every test starts from the defaults.
     */
    public void reset() {
        jdbc.sql("""
                TRUNCATE TABLE
                    ai_usage, idempotency_keys, notifications,
                    kb_feedback, kb_article_revisions, kb_article_tags, knowledge_articles,
                    ticket_sla, ticket_links, ticket_tags, ticket_attachments, ticket_comments, ticket_events, tickets,
                    team_memberships, user_permissions, user_roles, users,
                    spring_session_attributes, spring_session, audit_events, app_settings
                """).update();
        jdbc.sql("DELETE FROM ticket_categories WHERE id <> :id").param("id", DEFAULT_CATEGORY_ID).update();
        jdbc.sql("UPDATE ticket_categories SET default_team_id = :team WHERE id = :id")
                .param("team", DEFAULT_TEAM_ID).param("id", DEFAULT_CATEGORY_ID).update();
        jdbc.sql("DELETE FROM teams WHERE id <> :id").param("id", DEFAULT_TEAM_ID).update();
    }

    /** A user with the given roles; the e-mail address is the login. */
    public UUID user(String email, String displayName, Role... roles) {
        return user(email, displayName, false, roles);
    }

    public UUID user(String email, String displayName, boolean mustChangePassword, Role... roles) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO users (id, email, display_name, password_hash, status, must_change_password, created_at, updated_at)
                VALUES (:id, :email, :name, :hash, 'ACTIVE', :must, :now, :now)
                """)
                .param("id", id)
                .param("email", email.toLowerCase())
                .param("name", displayName)
                .param("hash", encoder.encode(PASSWORD))
                .param("must", mustChangePassword)
                .param("now", Jdbc.ts(Instant.now()))
                .update();
        for (Role role : roles) {
            jdbc.sql("INSERT INTO user_roles (user_id, role) VALUES (:id, :role)")
                    .param("id", id).param("role", role.name()).update();
        }
        return id;
    }

    public void disable(UUID userId) {
        jdbc.sql("UPDATE users SET status = 'DISABLED' WHERE id = :id").param("id", userId).update();
    }

    public void grant(UUID userId, Permission permission) {
        jdbc.sql("INSERT INTO user_permissions (user_id, permission) VALUES (:id, :permission)")
                .param("id", userId).param("permission", permission.name()).update();
    }

    /** A team with a unique name (suffix) so that tests never collide. */
    public UUID team(String name) {
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO teams (id, name, active) VALUES (:id, :name, true)")
                .param("id", id).param("name", name + " " + id.toString().substring(0, 8)).update();
        return id;
    }

    public void member(UUID teamId, UUID userId, TeamRole role) {
        jdbc.sql("INSERT INTO team_memberships (team_id, user_id, team_role) VALUES (:team, :user, :role)")
                .param("team", teamId).param("user", userId).param("role", role.name()).update();
    }

    /** A category of the given type (null = both) whose tickets go to {@code defaultTeamId}. */
    public UUID category(String name, String ticketType, UUID defaultTeamId) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO ticket_categories (id, name, ticket_type, default_team_id, active, sort_order)
                VALUES (:id, :name, :type, :team, true, 10)
                """)
                .param("id", id).param("name", name + " " + id.toString().substring(0, 8))
                .param("type", ticketType).param("team", defaultTeamId).update();
        return id;
    }
}
