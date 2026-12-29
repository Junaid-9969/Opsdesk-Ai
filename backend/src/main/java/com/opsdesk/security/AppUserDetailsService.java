package com.opsdesk.security;

import com.opsdesk.common.util.Texts;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/**
 * Looks accounts up by e-mail address for the login form. Whether an account is disabled is checked
 * <em>after</em> the password has been verified (see AuthService), so response time and error message are
 * identical for unknown e-mails, wrong passwords and disabled accounts.
 */
@Service
public class AppUserDetailsService implements UserDetailsService {

    private final AuthenticatedUserLoader loader;

    public AppUserDetailsService(AuthenticatedUserLoader loader) {
        this.loader = loader;
    }

    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        return loader.loadByEmail(Texts.normalizeEmail(email))
                .orElseThrow(() -> new UsernameNotFoundException("No such account"));
    }
}
