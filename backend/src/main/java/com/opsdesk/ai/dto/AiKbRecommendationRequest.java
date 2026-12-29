package com.opsdesk.ai.dto;

import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * Either {@code ticketId} (an existing ticket the caller may see) or {@code description} (a draft that has not been
 * submitted yet) is needed.
 */
public record AiKbRecommendationRequest(
        UUID ticketId,
        @Size(max = 200) String title,
        @Size(max = 10000) String description) {}
