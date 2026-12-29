package com.opsdesk;

import java.util.TimeZone;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * OpsDesk AI — IT service desk and incident-management API.
 *
 * <p>A modular monolith: every top-level package below {@code com.opsdesk} is one module
 * (tickets, sla, kb, ai, notifications, analytics, admin ...). Modules talk to each other through
 * Spring application events and small interfaces in their {@code api} packages, never through
 * each other's internals. See docs/architecture.md.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class OpsDeskApplication {

    public static void main(String[] args) {
        // Every timestamp is an Instant (UTC) and business calendars carry their own zone, so the JVM default zone must
        // not matter. Pinning it also stops the PostgreSQL driver from sending a legacy zone name such as
        // "Asia/Calcutta" as the session time zone, which newer PostgreSQL container images (without the legacy tz
        // names) reject with: FATAL: invalid value for parameter "TimeZone".
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        SpringApplication.run(OpsDeskApplication.class, args);
    }
}
