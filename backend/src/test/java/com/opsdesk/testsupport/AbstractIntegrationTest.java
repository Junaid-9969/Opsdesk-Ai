package com.opsdesk.testsupport;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

/**
 * Base class of the integration tests: the complete application (real security filter chain, real Flyway schema, real
 * PostgreSQL) driven through {@link MockMvc}.
 *
 * <ul>
 *   <li>The inline properties pin everything that must never come from a developer's {@code .env} file or shell
 *       environment: no AI provider, no SMTP, no scheduler, no demo seeder. Subclasses can add
 *       {@code @TestPropertySource} to switch one of them on for a particular test.
 *   <li>{@link #data} builds users, teams and memberships directly in the database; {@link #loginAs} signs a user in
 *       through the real {@code /auth/login} endpoint and returns a client that carries the session and CSRF cookies.
 *   <li>The mutable tables are emptied before every test; reference data from migration V2 (default team, category,
 *       calendar, SLA policies, settings) stays.
 * </ul>
 */
@SpringBootTest(properties = {
        "spring.config.import=optional:file:./no-such-file.properties",
        "opsdesk.ai.provider=none",
        "opsdesk.ai.api-key=",
        "opsdesk.scheduling.enabled=false",
        "opsdesk.seed.enabled=false",
        "opsdesk.bootstrap-admin.email=",
        "opsdesk.bootstrap-admin.password=",
        "opsdesk.security.bcrypt-strength=4",
        "opsdesk.security.login-max-failures=5",
        "spring.mail.host=",
        "server.servlet.session.cookie.secure=false"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
public abstract class AbstractIntegrationTest {

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected JdbcClient jdbc;

    @Autowired
    protected PasswordEncoder passwordEncoder;

    @Autowired
    protected JsonMapper json;

    protected TestData data;

    @BeforeEach
    void resetDatabase() {
        data = new TestData(jdbc, passwordEncoder);
        data.reset();
    }

    /** Signs the user in through {@code POST /api/v1/auth/login} with {@link TestData#PASSWORD}. */
    protected ApiClient loginAs(String email) throws Exception {
        return ApiClient.login(mvc, json, email, TestData.PASSWORD);
    }

    /** A client that has not signed in (still carries a CSRF token so that POSTs are accepted). */
    protected ApiClient anonymous() throws Exception {
        return ApiClient.anonymous(mvc, json);
    }
}
