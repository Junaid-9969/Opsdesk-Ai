package com.opsdesk.tickets.dto;

import com.opsdesk.common.limits.Limits;
import com.opsdesk.tickets.domain.Level;
import com.opsdesk.tickets.domain.Priority;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * Body of {@code PATCH /tickets/{id}} (staff only). Omitted fields stay unchanged. A priority that differs from what
 * impact and urgency produce is a manual override and needs a {@code reason}.
 */
public record UpdateTicketRequest(
        @Size(min = Limits.TITLE_MIN, max = Limits.TITLE_MAX,
                message = "The title must be between " + Limits.TITLE_MIN + " and " + Limits.TITLE_MAX + " characters.")
        String title,
        UUID categoryId,
        Priority priority,
        Level impact,
        Level urgency,
        List<String> tags,
        @Size(max = Limits.REASON_MAX, message = "The reason must be at most " + Limits.REASON_MAX + " characters.")
        String reason) {

    /** True when none of the editable fields is present (a reason alone changes nothing). */
    public boolean hasNoFields() {
        return title == null && categoryId == null && priority == null && impact == null && urgency == null
                && tags == null;
    }
}
