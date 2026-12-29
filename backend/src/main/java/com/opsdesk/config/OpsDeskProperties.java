package com.opsdesk.config;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

/**
 * Typed view of the {@code opsdesk.*} configuration (see application.yml). Every value can be
 * overridden by an environment variable; secrets are only ever read from the environment.
 *
 * <p>The records that carry secrets override {@code toString()} so that an accidental log statement
 * can never print a key or a password.
 */
@ConfigurationProperties(prefix = "opsdesk")
public record OpsDeskProperties(
        Security security,
        Storage storage,
        Mail mail,
        Ai ai,
        Seed seed,
        BootstrapAdmin bootstrapAdmin,
        Scheduling scheduling) {

    public record Security(
            List<String> corsAllowedOrigins,
            int bcryptStrength,
            int passwordMinLength,
            int loginMaxFailures,
            Duration loginWindow,
            boolean hstsEnabled) {

        public Security {
            corsAllowedOrigins = corsAllowedOrigins == null
                    ? List.of()
                    : corsAllowedOrigins.stream().map(String::trim).filter(s -> !s.isEmpty()).toList();
        }
    }

    public record Storage(
            String type,
            String localDir,
            DataSize maxFileSize,
            int maxFilesPerRequest,
            S3 s3) {

        public boolean isS3() {
            return "s3".equalsIgnoreCase(type);
        }
    }

    public record S3(
            String endpoint,
            String region,
            String bucket,
            String accessKey,
            String secretKey,
            boolean pathStyle) {

        @Override
        public String toString() {
            return "S3[endpoint=" + endpoint + ", region=" + region + ", bucket=" + bucket + ", credentials=***]";
        }
    }

    public record Mail(String from, String baseUrl) {}

    public record Ai(
            String provider,
            String baseUrl,
            String apiKey,
            String model,
            Duration timeout,
            int maxRetries,
            int maxPromptChars,
            int maxOutputTokens,
            double temperature) {

        @Override
        public String toString() {
            return "Ai[provider=" + provider + ", baseUrl=" + baseUrl + ", model=" + model + ", apiKey=***]";
        }
    }

    public record Seed(boolean enabled, String demoPassword) {
        @Override
        public String toString() {
            return "Seed[enabled=" + enabled + ", demoPassword=***]";
        }
    }

    public record BootstrapAdmin(String email, String password, String displayName) {
        public boolean configured() {
            return email != null && !email.isBlank() && password != null && !password.isBlank();
        }

        @Override
        public String toString() {
            return "BootstrapAdmin[email=" + email + ", password=***]";
        }
    }

    public record Scheduling(boolean enabled, Duration slaCheckDelay, String autoCloseCron, String housekeepingCron) {}
}
