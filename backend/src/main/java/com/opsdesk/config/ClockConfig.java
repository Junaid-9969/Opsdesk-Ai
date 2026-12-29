package com.opsdesk.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * One injectable {@link Clock}. Every class that needs "now" takes this bean instead of calling
 * {@code Instant.now()}, which is what makes SLA, auto-close and rate-limit logic testable.
 */
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
