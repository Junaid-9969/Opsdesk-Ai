package com.opsdesk.tickets.api;

import com.opsdesk.security.AppUser;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Lets other modules (dashboards) show tickets without re-implementing summary assembly. Implemented by the tickets
 * module.
 */
public interface TicketSummaryProvider {

    /**
     * The summaries for the given ids, in the order of {@code idsInOrder}. Ids the viewer may not see, and unknown ids,
     * are silently left out (visibility rules of {@code TicketVisibility} apply).
     */
    List<TicketSummaryDto> byIds(Collection<UUID> idsInOrder, AppUser viewer);
}
