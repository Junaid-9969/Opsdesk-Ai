package com.opsdesk.auth;

import com.opsdesk.audit.AuditAction;
import com.opsdesk.audit.AuditEntityType;
import com.opsdesk.audit.AuditService;
import com.opsdesk.auth.dto.ChangePasswordRequest;
import com.opsdesk.auth.dto.CurrentUserDto;
import com.opsdesk.auth.dto.LoginRequest;
import com.opsdesk.auth.dto.TeamMembershipDto;
import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.jdbc.Jdbc;
import com.opsdesk.common.util.Texts;
import com.opsdesk.common.web.RequestContext;
import com.opsdesk.security.AppUser;
import com.opsdesk.security.CurrentUser;
import com.opsdesk.security.LoginRateLimiter;
import com.opsdesk.security.Permission;
import com.opsdesk.security.PasswordPolicy;
import com.opsdesk.security.Role;
import com.opsdesk.teams.TeamRole;
import com.opsdesk.users.User;
import com.opsdesk.users.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sign-in, sign-out and password change.
 *
 * <p>Sign-in is deliberately uniform: an unknown e-mail, a wrong password and a disabled account all produce the same
 * answer (INVALID_CREDENTIALS) after the same amount of work, so the form cannot be used to discover which accounts
 * exist. Failures are counted per account and per client address ({@link LoginRateLimiter}) and audited; a successful
 * sign-in gets a new session id and a new CSRF token.
 */
@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final AuthenticationManager authenticationManager;
    private final SecurityContextRepository securityContextRepository;
    private final SessionAuthenticationStrategy sessionAuthenticationStrategy;
    private final LoginRateLimiter rateLimiter;
    private final AuditService audit;
    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicy passwordPolicy;
    private final SessionRevoker sessionRevoker;
    private final CurrentUser currentUser;
    private final JdbcClient jdbc;
    private final Clock clock;

    public AuthService(
            AuthenticationManager authenticationManager,
            SecurityContextRepository securityContextRepository,
            SessionAuthenticationStrategy sessionAuthenticationStrategy,
            LoginRateLimiter rateLimiter,
            AuditService audit,
            UserRepository users,
            PasswordEncoder passwordEncoder,
            PasswordPolicy passwordPolicy,
            SessionRevoker sessionRevoker,
            CurrentUser currentUser,
            JdbcClient jdbc,
            Clock clock) {
        this.authenticationManager = authenticationManager;
        this.securityContextRepository = securityContextRepository;
        this.sessionAuthenticationStrategy = sessionAuthenticationStrategy;
        this.rateLimiter = rateLimiter;
        this.audit = audit;
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicy = passwordPolicy;
        this.sessionRevoker = sessionRevoker;
        this.currentUser = currentUser;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public CurrentUserDto login(LoginRequest request, HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        String email = Texts.normalizeEmail(request.email());
        String clientIp = RequestContext.clientIp().orElse("unknown");
        rateLimiter.check(clientIp, email);

        Authentication authenticated;
        try {
            authenticated = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(email, request.password()));
        } catch (AuthenticationException ex) {
            throw failedLogin(clientIp, email);
        }
        AppUser user = (AppUser) authenticated.getPrincipal();
        if (!user.isEnabled()) {
            // Correct password, disabled account: indistinguishable from a wrong password for the caller.
            throw failedLogin(clientIp, email);
        }

        rateLimiter.recordSuccess(email);
        // New session id (no session fixation) and a new CSRF token, then store the identity in the session.
        sessionAuthenticationStrategy.onAuthentication(authenticated, httpRequest, httpResponse);
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authenticated);
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, httpRequest, httpResponse);

        jdbc.sql("UPDATE users SET last_login_at = :now WHERE id = :id")
                .param("now", Jdbc.ts(clock.instant()))
                .param("id", user.getId())
                .update();
        audit.recordAs(user.getId(), user.getEmail(), AuditAction.LOGIN_SUCCEEDED, AuditEntityType.USER, user.getId(),
                "Signed in", Map.of());
        return describe(user);
    }

    public void logout(HttpServletRequest request) {
        currentUser.optional().ifPresent(user ->
                audit.record(AuditAction.LOGOUT, AuditEntityType.USER, user.getId(), "Signed out", Map.of()));
        SecurityContextHolder.clearContext();
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
    }

    /** The signed-in user, with team names, for GET /auth/me. */
    public CurrentUserDto me() {
        return describe(currentUser.require());
    }

    @Transactional
    public void changePassword(ChangePasswordRequest request, HttpServletRequest httpRequest) {
        AppUser principal = currentUser.require();
        User user = users.findById(principal.getId()).orElseThrow(ApiException::unauthenticated);
        String clientIp = RequestContext.clientIp().orElse("unknown");
        String email = Texts.normalizeEmail(user.getEmail());

        rateLimiter.check(clientIp, email);
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            rateLimiter.recordFailure(clientIp, email);
            throw ApiException.validation("currentPassword", "The current password is incorrect.");
        }
        passwordPolicy.require(request.newPassword(), user.getEmail(), "newPassword");
        if (passwordEncoder.matches(request.newPassword(), user.getPasswordHash())) {
            throw ApiException.validation("newPassword", "Choose a password that is different from the current one.");
        }

        user.changePassword(passwordEncoder.encode(request.newPassword()), false, clock.instant());
        users.save(user);
        audit.record(AuditAction.PASSWORD_CHANGED, AuditEntityType.USER, user.getId(), "Password changed", Map.of());

        // Every other device is signed out; this one stays.
        HttpSession session = httpRequest.getSession(false);
        sessionRevoker.revokeAllExcept(user.getId(), session == null ? null : session.getId());
    }

    // ---- helpers ---------------------------------------------------------------------------

    private ApiException failedLogin(String clientIp, String email) {
        rateLimiter.recordFailure(clientIp, email);
        try {
            audit.recordSystem(AuditAction.LOGIN_FAILED, AuditEntityType.USER, null,
                    "Failed sign-in attempt", Map.of("email", Texts.truncate(email, 100)));
        } catch (RuntimeException ex) {
            // A broken audit write must not turn a normal 401 into a 500.
            log.warn("Could not audit a failed sign-in", ex);
        }
        return ApiException.invalidCredentials();
    }

    private CurrentUserDto describe(AppUser user) {
        List<TeamMembershipDto> teams = jdbc.sql("""
                        SELECT tm.team_id, t.name, tm.team_role
                          FROM team_memberships tm JOIN teams t ON t.id = tm.team_id AND t.active
                         WHERE tm.user_id = :id
                         ORDER BY t.name
                        """)
                .param("id", user.getId())
                .query((rs, rowNum) -> new TeamMembershipDto(
                        Jdbc.uuid(rs, "team_id"), rs.getString("name"), TeamRole.valueOf(rs.getString("team_role"))))
                .list();
        List<Role> roles = user.getRoles().stream().sorted(Comparator.naturalOrder()).toList();
        List<Permission> permissions = user.getPermissions().stream().sorted(Comparator.naturalOrder()).toList();
        return new CurrentUserDto(user.getId(), user.getEmail(), user.getDisplayName(), roles, permissions, teams,
                user.isMustChangePassword());
    }
}
