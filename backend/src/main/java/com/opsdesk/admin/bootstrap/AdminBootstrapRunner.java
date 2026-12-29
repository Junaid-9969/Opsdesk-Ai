package com.opsdesk.admin.bootstrap;

import com.opsdesk.audit.AuditAction;
import com.opsdesk.audit.AuditEntityType;
import com.opsdesk.audit.AuditService;
import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.util.Texts;
import com.opsdesk.config.OpsDeskProperties;
import com.opsdesk.security.PasswordPolicy;
import com.opsdesk.security.Role;
import com.opsdesk.users.User;
import com.opsdesk.users.UserRepository;
import java.time.Clock;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Creates the first administrator at start-up from {@code OPSDESK_BOOTSTRAP_ADMIN_EMAIL} and
 * {@code OPSDESK_BOOTSTRAP_ADMIN_PASSWORD}, so a fresh production system is not locked and carries no built-in
 * credentials. The password is hashed at once, the account must change it at the first sign-in, and nothing about it is
 * logged. See {@link BootstrapPlanner} for when this does nothing.
 */
@Component
public class AdminBootstrapRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrapRunner.class);
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private final OpsDeskProperties properties;
    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicy passwordPolicy;
    private final AuditService audit;
    private final JdbcClient jdbc;
    private final Clock clock;
    private final TransactionTemplate transaction;

    public AdminBootstrapRunner(OpsDeskProperties properties, UserRepository users, PasswordEncoder passwordEncoder,
                                PasswordPolicy passwordPolicy, AuditService audit, JdbcClient jdbc, Clock clock,
                                PlatformTransactionManager transactionManager) {
        this.properties = properties;
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicy = passwordPolicy;
        this.audit = audit;
        this.jdbc = jdbc;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    @Override
    public void run(ApplicationArguments args) {
        OpsDeskProperties.BootstrapAdmin config = properties.bootstrapAdmin();
        if (config == null) {
            return;
        }
        try {
            transaction.executeWithoutResult(status -> bootstrap(config));
        } catch (DataIntegrityViolationException ex) {
            // another instance created the same account at the same moment: the unique index decided, nothing to do
            log.info("The bootstrap administrator was created by another instance.");
        }
    }

    private void bootstrap(OpsDeskProperties.BootstrapAdmin config) {
        // one instance at a time: a second instance waits here and then finds the administrator already there
        jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended('opsdesk-bootstrap-admin', 0))").query().singleRow();

        String email = Texts.normalizeEmail(config.email());
        long activeAdmins = jdbc.sql("""
                        SELECT count(*) FROM users u
                         WHERE u.status = 'ACTIVE'
                           AND EXISTS (SELECT 1 FROM user_roles r WHERE r.user_id = u.id AND r.role = 'ADMIN')
                        """)
                .query(Long.class).single();
        boolean emailExists = email != null && !email.isBlank() && users.existsByEmailIgnoreCase(email);

        switch (BootstrapPlanner.decide(email, config.password(), activeAdmins, emailExists)) {
            case NOT_CONFIGURED, ADMIN_EXISTS -> { /* the normal cases */ }
            case INCOMPLETE -> log.warn("Bootstrap administrator not created: set both OPSDESK_BOOTSTRAP_ADMIN_EMAIL and "
                    + "OPSDESK_BOOTSTRAP_ADMIN_PASSWORD, or neither.");
            case EMAIL_TAKEN -> log.warn("Bootstrap administrator not created: an account with the configured e-mail "
                    + "address already exists but is not an active administrator. It was left unchanged.");
            case CREATE -> create(config, email);
        }
    }

    private void create(OpsDeskProperties.BootstrapAdmin config, String email) {
        if (!EMAIL.matcher(email).matches() || email.length() > 254) {
            throw new IllegalStateException("OPSDESK_BOOTSTRAP_ADMIN_EMAIL is not a valid e-mail address.");
        }
        try {
            passwordPolicy.require(config.password(), email, "password");
        } catch (ApiException ex) {
            // name the setting and the rule, never the value
            throw new IllegalStateException("OPSDESK_BOOTSTRAP_ADMIN_PASSWORD does not meet the password policy: "
                    + ex.getMessage());
        }
        String displayName = Texts.cleanSingleLine(config.displayName());
        if (displayName == null || displayName.length() < 2) {
            displayName = "System Administrator";
        }
        User admin = User.create(UUID.randomUUID(), email, displayName, passwordEncoder.encode(config.password()),
                Set.of(Role.ADMIN), true, clock.instant());
        users.saveAndFlush(admin);
        audit.recordSystem(AuditAction.BOOTSTRAP_ADMIN_CREATED, AuditEntityType.USER, admin.getId(),
                "Bootstrap administrator " + email + " created", Map.of("email", email));
        log.info("Bootstrap administrator {} created. The password must be changed at the first sign-in; remove "
                + "OPSDESK_BOOTSTRAP_ADMIN_PASSWORD from the environment afterwards.", email);
    }
}
