package com.opsdesk.security;

import com.opsdesk.common.error.ErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.Optional;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Runs on every request that carries a session. It replaces the principal that was stored in the session
 * with a freshly loaded one, so that
 * <ul>
 *   <li>a disabled or removed account is signed out on its very next request,
 *   <li>role, permission and team changes apply immediately (no stale permissions, no cache to invalidate),
 *   <li>an account flagged {@code must_change_password} can use nothing but the authentication endpoints.
 * </ul>
 * The refreshed context lives for this request only; it is never written back to the session.
 *
 * <p>Deliberately <em>not</em> a Spring bean: it is added to the security filter chain in {@link SecurityConfig}
 * and must not be registered a second time as a plain servlet filter.
 */
final class UserRefreshFilter extends OncePerRequestFilter {

    private static final String AUTH_PATH = "/api/v1/auth/";
    private static final String META_CONFIG_PATH = "/api/v1/meta/config";

    private final AuthenticatedUserLoader loader;
    private final SecurityErrorWriter errors;

    UserRefreshFilter(AuthenticatedUserLoader loader, SecurityErrorWriter errors) {
        this.loader = loader;
        this.errors = errors;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication current = SecurityContextHolder.getContext().getAuthentication();
        if (current != null && current.isAuthenticated() && current.getPrincipal() instanceof AppUser stored) {
            Optional<AppUser> fresh = loader.loadById(stored.getId());
            if (fresh.isEmpty() || !fresh.get().isEnabled()) {
                endSession(request);
            } else {
                AppUser user = fresh.get();
                if (user.isMustChangePassword() && !isAllowedWhilePasswordChangeIsPending(request)) {
                    errors.write(request, response, ErrorCode.PASSWORD_CHANGE_REQUIRED,
                            "You must set a new password before you can continue.");
                    return;
                }
                SecurityContext refreshed = SecurityContextHolder.createEmptyContext();
                refreshed.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, user.getAuthorities()));
                SecurityContextHolder.setContext(refreshed);
            }
        }
        chain.doFilter(request, response);
    }

    private static boolean isAllowedWhilePasswordChangeIsPending(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.startsWith(AUTH_PATH) || path.equals(META_CONFIG_PATH);
    }

    private static void endSession(HttpServletRequest request) {
        SecurityContextHolder.clearContext();
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
    }
}
