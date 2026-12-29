package com.opsdesk.meta;

import java.util.List;

/** Non-sensitive configuration the UI needs before and after sign-in. Mirrors {@code AppConfig} in api.models.ts. */
public record AppConfigDto(
        String appName,
        String version,
        Upload upload,
        Limits limits,
        PasswordPolicy passwordPolicy,
        Workflow workflow,
        String websocketPath) {

    public record Upload(long maxFileSizeBytes, List<String> allowedExtensions, int maxFilesPerTicketRequest) {}

    public record Limits(int titleMax, int descriptionMax, int commentMax, int resolutionSummaryMax) {}

    public record PasswordPolicy(int minLength, int maxLength, String description) {}

    public record Workflow(int reopenWindowDays, int autoCloseAfterDays) {}
}
