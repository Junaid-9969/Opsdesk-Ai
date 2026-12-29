package com.opsdesk.testsupport;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * One PostgreSQL 16 container per Spring test context (and therefore, thanks to context caching, per test run). Spring
 * Boot wires the datasource to it through {@code @ServiceConnection}; Flyway then applies the real migrations, so
 * integration tests exercise the same schema, triggers and indexes as production.
 *
 * <p>Integration tests need a running Docker daemon. They are executed by {@code mvn verify} (maven-failsafe,
 * classes named {@code *IT}).
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer("postgres:16-alpine");
    }
}
