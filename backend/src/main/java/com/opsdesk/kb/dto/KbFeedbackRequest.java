package com.opsdesk.kb.dto;

import jakarta.validation.constraints.NotNull;

public record KbFeedbackRequest(@NotNull(message = "Say whether the article helped.") Boolean helpful) {}
