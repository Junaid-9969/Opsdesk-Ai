package com.opsdesk.ai.service;

import com.opsdesk.ai.dto.AiKbRecommendationRequest;
import com.opsdesk.ai.dto.AiKbRecommendations;
import com.opsdesk.ai.dto.AiKbRecommendations.KbRecommendation;
import com.opsdesk.common.error.ApiException;
import com.opsdesk.kb.api.KbSearchPort;
import com.opsdesk.security.AppUser;
import com.opsdesk.tickets.api.TicketText;
import com.opsdesk.tickets.api.TicketTextProvider;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Knowledge-base articles for a problem description. Retrieval is PostgreSQL full-text search over the articles the
 * caller may read, so it works with no AI at all; the result says so ({@code aiAssisted = false}).
 */
@Service
@Transactional(readOnly = true)
public class KbRecommendationService {

    static final int LIMIT = 5;
    static final int MAX_TEXT_CHARS = 6000;
    static final String KEYWORD_NOTICE = "Matched by keyword search. AI ranking is not available.";
    static final String NO_MATCH_NOTICE = "No published article matches this description yet.";

    private final KbSearchPort kb;
    private final TicketTextProvider tickets;

    public KbRecommendationService(KbSearchPort kb, TicketTextProvider tickets) {
        this.kb = kb;
        this.tickets = tickets;
    }

    public AiKbRecommendations recommend(AiKbRecommendationRequest request, AppUser viewer) {
        List<KbRecommendation> found = kb.findRelevant(textOf(request, viewer), viewer, LIMIT).stream()
                .map(article -> new KbRecommendation(article, null))
                .toList();
        return new AiKbRecommendations(found, false, found.isEmpty() ? NO_MATCH_NOTICE : KEYWORD_NOTICE);
    }

    /** The text to search with: an existing ticket the viewer may see, or the draft the caller typed. */
    static String combine(String title, String description) {
        String joined = ((title == null ? "" : title.strip()) + "\n" + (description == null ? "" : description.strip())).strip();
        return joined.length() <= MAX_TEXT_CHARS ? joined : joined.substring(0, MAX_TEXT_CHARS);
    }

    private String textOf(AiKbRecommendationRequest request, AppUser viewer) {
        if (request.ticketId() != null) {
            TicketText ticket = tickets.visibleText(request.ticketId(), viewer);
            return combine(ticket.title(), ticket.description());
        }
        String text = combine(request.title(), request.description());
        if (text.isBlank()) {
            throw ApiException.validation("description", "Describe the problem, or pass the id of an existing ticket.");
        }
        return text;
    }
}
