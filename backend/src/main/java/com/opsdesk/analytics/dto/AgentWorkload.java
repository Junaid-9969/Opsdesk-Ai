package com.opsdesk.analytics.dto;

import java.util.UUID;

public record AgentWorkload(UUID userId, String displayName, long open, long atRisk, long overdue) {}
