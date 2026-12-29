package com.opsdesk.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opsdesk.admin.bootstrap.AdminBootstrapRunner;
import com.opsdesk.security.Role;
import com.opsdesk.testsupport.AbstractIntegrationTest;
import com.opsdesk.testsupport.ApiClient;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;

/**
 * The first-administrator bootstrap against a real database. The context is started with the bootstrap variables set
 * (dynamic properties win over the blanks the base class pins), the base class empties the users before each test, and the
 * test runs the runner again, which is exactly what a restart does.
 */
class AdminBootstrapIT extends AbstractIntegrationTest {

    private static final String EMAIL = "first.admin@example.com";
    private static final String PASSWORD = "Bootstrap-Pass-2026!";

    @DynamicPropertySource
    static void bootstrapAdmin(DynamicPropertyRegistry registry) {
        registry.add("opsdesk.bootstrap-admin.email", () -> EMAIL);
        registry.add("opsdesk.bootstrap-admin.password", () -> PASSWORD);
        registry.add("opsdesk.bootstrap-admin.display-name", () -> "First Admin");
    }

    @Autowired
    private AdminBootstrapRunner runner;

    private void restart() throws Exception {
        runner.run(new DefaultApplicationArguments());
    }

    private long count(String sql) {
        return jdbc.sql(sql).query(Long.class).single();
    }

    @Test
    void aFreshSystemGetsOneAdministratorWhoMustChangeThePassword() throws Exception {
        assertEquals(0, count("SELECT count(*) FROM users"));
        restart();
        assertEquals(1, count("SELECT count(*) FROM users WHERE email = '" + EMAIL + "' AND status = 'ACTIVE' AND must_change_password"));
        List<String> roles = jdbc.sql("SELECT r.role FROM user_roles r JOIN users u ON u.id = r.user_id WHERE u.email = :e")
                .param("e", EMAIL).query(String.class).list();
        assertEquals(List.of("ADMIN"), roles);
        assertEquals(1, count("SELECT count(*) FROM audit_events WHERE action = 'BOOTSTRAP_ADMIN_CREATED'"));
        assertEquals(0, count("SELECT count(*) FROM audit_events WHERE summary LIKE '%" + PASSWORD + "%' OR details LIKE '%" + PASSWORD + "%'"));

        ApiClient admin = ApiClient.login(mvc, json, EMAIL, PASSWORD);
        JsonNode error = json.readTree(admin.get("/api/v1/admin/users").andExpect(status().isForbidden())
                .andReturn().getResponse().getContentAsString());
        assertEquals("PASSWORD_CHANGE_REQUIRED", error.path("code").asString());
    }

    @Test
    void runningItAgainNeverChangesAnythingOnceAnAdministratorExists() throws Exception {
        restart();
        jdbc.sql("UPDATE users SET display_name = 'Renamed Admin' WHERE email = :e").param("e", EMAIL).update();
        restart();
        restart();
        assertEquals(1, count("SELECT count(*) FROM users"));
        assertEquals("Renamed Admin", jdbc.sql("SELECT display_name FROM users WHERE email = :e").param("e", EMAIL)
                .query(String.class).single());
        assertEquals(1, count("SELECT count(*) FROM audit_events WHERE action = 'BOOTSTRAP_ADMIN_CREATED'"));
    }

    @Test
    void anExistingAccountWithThatEmailThatIsNotAnAdministratorIsLeftAlone() throws Exception {
        data.user(EMAIL, "Somebody Else", Role.AGENT);
        restart();
        assertEquals(1, count("SELECT count(*) FROM users"));
        assertTrue(jdbc.sql("SELECT r.role FROM user_roles r JOIN users u ON u.id = r.user_id WHERE u.email = :e")
                .param("e", EMAIL).query(String.class).list().equals(List.of("AGENT")));
        assertEquals(0, count("SELECT count(*) FROM audit_events WHERE action = 'BOOTSTRAP_ADMIN_CREATED'"));
    }
}
