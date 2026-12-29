package com.opsdesk.admin.users;

import com.opsdesk.admin.users.dto.AdminUserDto;
import com.opsdesk.admin.users.dto.CreateUserRequest;
import com.opsdesk.admin.users.dto.ResetPasswordRequest;
import com.opsdesk.admin.users.dto.UpdateUserRequest;
import com.opsdesk.admin.users.dto.UserSearchParams;
import com.opsdesk.audit.AuditAction;
import com.opsdesk.audit.AuditEntityType;
import com.opsdesk.audit.AuditService;
import com.opsdesk.auth.SessionRevoker;
import com.opsdesk.auth.dto.TeamMembershipDto;
import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.jdbc.Jdbc;
import com.opsdesk.common.util.Texts;
import com.opsdesk.common.web.PageParams;
import com.opsdesk.common.web.PageResponse;
import com.opsdesk.security.PasswordPolicy;
import com.opsdesk.security.Permission;
import com.opsdesk.security.Role;
import com.opsdesk.teams.TeamRole;
import com.opsdesk.users.User;
import com.opsdesk.users.UserRepository;
import com.opsdesk.users.UserStatus;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Administration of accounts. Accounts are never deleted, only disabled, so that history keeps its authors. Every change
 * is audited; passwords never appear in audit details or logs.
 */
@Service
public class UserAdminService {

    private static final Map<String, String> SORT_COLUMNS;

    static {
        Map<String, String> columns = new LinkedHashMap<>();
        columns.put("displayName", "lower(u.display_name)");
        columns.put("email", "lower(u.email)");
        columns.put("createdAt", "u.created_at");
        columns.put("lastLoginAt", "u.last_login_at");
        columns.put("status", "u.status");
        SORT_COLUMNS = Collections.unmodifiableMap(columns);
    }

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicy passwordPolicy;
    private final SessionRevoker sessions;
    private final AuditService audit;
    private final JdbcClient jdbc;
    private final Clock clock;

    public UserAdminService(UserRepository users, PasswordEncoder passwordEncoder, PasswordPolicy passwordPolicy,
                            SessionRevoker sessions, AuditService audit, JdbcClient jdbc, Clock clock) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicy = passwordPolicy;
        this.sessions = sessions;
        this.audit = audit;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    // ---- read ---------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public PageResponse<AdminUserDto> search(UserSearchParams p) {
        PageParams page = PageParams.parse(p.page(), p.size(), p.sort(), SORT_COLUMNS, "displayName", true);
        List<String> where = new ArrayList<>();
        Map<String, Object> params = new HashMap<>();
        String q = Texts.cleanSingleLine(p.q());
        if (q != null && !q.isEmpty()) {
            where.add("(lower(u.email) LIKE :q ESCAPE '\\' OR lower(u.display_name) LIKE :q ESCAPE '\\')");
            params.put("q", "%" + Texts.escapeLike(q.toLowerCase(Locale.ROOT)) + "%");
        }
        if (p.role() != null) {
            where.add("EXISTS (SELECT 1 FROM user_roles r WHERE r.user_id = u.id AND r.role = :role)");
            params.put("role", p.role().name());
        }
        if (p.status() != null) {
            where.add("u.status = :status");
            params.put("status", p.status().name());
        }
        String from = " FROM users u" + (where.isEmpty() ? "" : " WHERE " + String.join(" AND ", where));
        long total = jdbc.sql("SELECT COUNT(*)" + from).params(params).query(Long.class).single();
        params.put("limit", page.size());
        params.put("offset", page.offset());
        List<UUID> ids = total == 0 ? List.of()
                : jdbc.sql("SELECT u.id" + from + page.orderBy("u.id") + " LIMIT :limit OFFSET :offset")
                        .params(params).query(UUID.class).list();
        Map<UUID, User> byId = users.findAllById(ids).stream().collect(Collectors.toMap(User::getId, u -> u));
        List<User> ordered = ids.stream().map(byId::get).filter(Objects::nonNull).toList();
        return PageResponse.of(toDtos(ordered), page.page(), page.size(), total);
    }

    @Transactional(readOnly = true)
    public AdminUserDto get(UUID id) {
        return toDtos(List.of(load(id))).get(0);
    }

    private User load(UUID id) {
        return users.findById(id).orElseThrow(() -> ApiException.notFound("User"));
    }

    private List<AdminUserDto> toDtos(List<User> list) {
        Map<UUID, List<TeamMembershipDto>> teamsByUser = new HashMap<>();
        if (!list.isEmpty()) {
            record Row(UUID userId, TeamMembershipDto team) {}
            jdbc.sql("""
                            SELECT m.user_id, m.team_id, t.name, m.team_role
                              FROM team_memberships m JOIN teams t ON t.id = m.team_id
                             WHERE m.user_id IN (:ids)
                             ORDER BY lower(t.name)
                            """)
                    .param("ids", list.stream().map(User::getId).toList())
                    .query((rs, n) -> new Row(Jdbc.uuid(rs, "user_id"), new TeamMembershipDto(Jdbc.uuid(rs, "team_id"),
                            rs.getString("name"), TeamRole.valueOf(rs.getString("team_role")))))
                    .list()
                    .forEach(row -> teamsByUser.computeIfAbsent(row.userId(), k -> new ArrayList<>()).add(row.team()));
        }
        return list.stream()
                .map(u -> new AdminUserDto(u.getId(), u.getEmail(), u.getDisplayName(), u.getStatus(),
                        u.getRoles().stream().sorted().toList(), u.getExtraPermissions().stream().sorted().toList(),
                        teamsByUser.getOrDefault(u.getId(), List.of()), u.isMustChangePassword(), u.getLastLoginAt(),
                        u.getCreatedAt()))
                .toList();
    }

    // ---- create -------------------------------------------------------------------------------

    @Transactional
    public AdminUserDto create(CreateUserRequest request) {
        String email = Texts.normalizeEmail(request.email());
        if (email == null || email.isBlank()) {
            throw ApiException.validation("email", "Enter an e-mail address.");
        }
        if (users.existsByEmailIgnoreCase(email)) {
            throw ApiException.validation("email", "An account with this e-mail address already exists.");
        }
        String displayName = displayName(request.displayName());
        Set<Role> roles = UserRules.validateRoles(request.roles());
        passwordPolicy.require(request.temporaryPassword(), email, "temporaryPassword");

        User user = User.create(UUID.randomUUID(), email, displayName,
                passwordEncoder.encode(request.temporaryPassword()), roles, true, clock.instant());
        users.saveAndFlush(user);
        audit.record(AuditAction.USER_CREATED, AuditEntityType.USER, user.getId(), "User " + email + " created",
                Map.of("email", email, "displayName", displayName, "roles", names(roles)));
        return toDtos(List.of(user)).get(0);
    }

    // ---- update -------------------------------------------------------------------------------

    @Transactional
    public AdminUserDto update(UUID actorId, UUID id, UpdateUserRequest request) {
        User user = load(id);
        Set<Role> newRoles = UserRules.validateRoles(request.roles());
        Set<Permission> newExtra = UserRules.validateExtraPermissions(newRoles, request.extraPermissions());
        UserStatus newStatus = request.status();
        String newName = displayName(request.displayName());

        boolean targetIsAdmin = user.getRoles().contains(Role.ADMIN);
        boolean targetIsActiveAdmin = targetIsAdmin && user.isActive();
        long activeAdmins = 0;
        if (targetIsActiveAdmin) {
            // serialise concurrent demotions: two administrators demoting each other must not leave nobody
            jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended('opsdesk-admin-guard', 0))").query().singleRow();
            activeAdmins = countActiveAdmins();
        }
        UserRules.assertUpdateAllowed(actorId, id, targetIsAdmin, targetIsActiveAdmin, newStatus, newRoles, activeAdmins);

        String oldName = user.getDisplayName();
        UserStatus oldStatus = user.getStatus();
        Set<Role> oldRoles = copy(user.getRoles(), Role.class);
        Set<Permission> oldExtra = copy(user.getExtraPermissions(), Permission.class);

        user.update(newName, newStatus, newRoles, newExtra, clock.instant());
        users.saveAndFlush(user);

        String email = user.getEmail();
        if (!oldName.equals(newName)) {
            audit.record(AuditAction.USER_UPDATED, AuditEntityType.USER, id, "Display name of " + email + " changed",
                    Map.of("from", oldName, "to", newName));
        }
        if (!oldRoles.equals(newRoles)) {
            audit.record(AuditAction.USER_ROLES_CHANGED, AuditEntityType.USER, id, "Roles of " + email + " changed",
                    Map.of("from", names(oldRoles), "to", names(newRoles)));
        }
        if (!oldExtra.equals(newExtra)) {
            audit.record(AuditAction.USER_PERMISSIONS_CHANGED, AuditEntityType.USER, id,
                    "Extra permissions of " + email + " changed", Map.of("from", names(oldExtra), "to", names(newExtra)));
        }
        if (oldStatus != newStatus) {
            if (newStatus == UserStatus.DISABLED) {
                audit.record(AuditAction.USER_DISABLED, AuditEntityType.USER, id, "Account " + email + " disabled",
                        Map.of("email", email));
                sessions.revokeAll(id);
            } else {
                audit.record(AuditAction.USER_ENABLED, AuditEntityType.USER, id, "Account " + email + " enabled",
                        Map.of("email", email));
            }
        }
        return toDtos(List.of(user)).get(0);
    }

    // ---- password -----------------------------------------------------------------------------

    /** Sets a temporary password; the person must change it at the next sign-in, and every session they have ends now. */
    @Transactional
    public void resetPassword(UUID id, ResetPasswordRequest request) {
        User user = load(id);
        passwordPolicy.require(request.temporaryPassword(), user.getEmail(), "temporaryPassword");
        user.changePassword(passwordEncoder.encode(request.temporaryPassword()), true, clock.instant());
        users.saveAndFlush(user);
        sessions.revokeAll(id);
        audit.record(AuditAction.USER_PASSWORD_RESET, AuditEntityType.USER, id,
                "Password of " + user.getEmail() + " reset", Map.of("email", user.getEmail()));
    }

    // ---- helpers ------------------------------------------------------------------------------

    long countActiveAdmins() {
        return jdbc.sql("""
                        SELECT count(*) FROM users u
                         WHERE u.status = 'ACTIVE'
                           AND EXISTS (SELECT 1 FROM user_roles r WHERE r.user_id = u.id AND r.role = 'ADMIN')
                        """)
                .query(Long.class).single();
    }

    private static String displayName(String raw) {
        String name = Texts.cleanSingleLine(raw);
        if (name == null || name.length() < 2 || name.length() > 100) {
            throw ApiException.validation("displayName", "The name must be between 2 and 100 characters.");
        }
        return name;
    }

    private static <E extends Enum<E>> Set<E> copy(Collection<E> values, Class<E> type) {
        EnumSet<E> copy = EnumSet.noneOf(type);
        copy.addAll(values);
        return copy;
    }

    private static String names(Collection<? extends Enum<?>> values) {
        return values.stream().sorted().map(Enum::name).collect(Collectors.joining(", "));
    }
}
