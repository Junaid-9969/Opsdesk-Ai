package com.opsdesk.security;

import com.opsdesk.common.error.ApiException;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Access to the signed-in user for services and controllers. The identity always comes from the server-side
 * security context, never from a request parameter or body.
 */
@Component
public class CurrentUser {

    public Optional<AppUser> optional() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated() && authentication.getPrincipal() instanceof AppUser user) {
            return Optional.of(user);
        }
        return Optional.empty();
    }

    /** The signed-in user; throws 401 when there is none. */
    public AppUser require() {
        return optional().orElseThrow(ApiException::unauthenticated);
    }

    public UUID requireId() {
        return require().getId();
    }
}
