package com.opsdesk.ai.web;

import com.opsdesk.ai.dto.AiKbRecommendationRequest;
import com.opsdesk.ai.dto.AiKbRecommendations;
import com.opsdesk.ai.dto.AiStatusDto;
import com.opsdesk.ai.dto.AiTextDto;
import com.opsdesk.ai.dto.RecurringInsightsDto;
import com.opsdesk.ai.service.AiAvailabilityService;
import com.opsdesk.ai.service.KbRecommendationService;
import com.opsdesk.ai.service.RecurringInsightsService;
import com.opsdesk.ai.service.TicketAiService;
import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.web.ApiPaths;
import com.opsdesk.security.AppUser;
import com.opsdesk.security.CurrentUser;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI-assisted operations. Ticket summaries and reply drafts use the connected language model and answer
 * {@code 503 AI_UNAVAILABLE} with an explanation while none is connected; triage and natural-language search are not
 * built yet and always answer 503. The knowledge-base suggestions and the recurring-problem statistics do not need a
 * model and always work.
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/ai")
@Tag(name = "AI")
public class AiController {

    private final AiAvailabilityService availability;
    private final KbRecommendationService recommendations;
    private final RecurringInsightsService insights;
    private final TicketAiService ticketAi;
    private final CurrentUser currentUser;

    public AiController(AiAvailabilityService availability, KbRecommendationService recommendations,
                        RecurringInsightsService insights, TicketAiService ticketAi, CurrentUser currentUser) {
        this.availability = availability;
        this.recommendations = recommendations;
        this.insights = insights;
        this.ticketAi = ticketAi;
        this.currentUser = currentUser;
    }

    @GetMapping("/status")
    public AiStatusDto status() {
        return availability.status(currentUser.require().getId());
    }

    @PostMapping("/kb-recommendations")
    @PreAuthorize("hasAnyAuthority('AI_SELF_SERVICE', 'AI_ASSIST')")
    public AiKbRecommendations kbRecommendations(@Valid @RequestBody AiKbRecommendationRequest request) {
        return recommendations.recommend(request, currentUser.require());
    }

    @GetMapping("/insights/recurring")
    @PreAuthorize("hasAuthority('AI_INSIGHTS')")
    public RecurringInsightsDto recurring(@RequestParam(required = false) Integer days,
                                          @RequestParam(required = false) UUID teamId) {
        AppUser viewer = currentUser.require();
        return insights.insights(viewer, teamId, days);
    }

    @PostMapping("/triage")
    @PreAuthorize("hasAuthority('AI_ASSIST')")
    public void triage() {
        throw ApiException.aiUnavailable("AI triage is not available in this version yet.");
    }

    @PostMapping("/tickets/{id}/summary")
    @PreAuthorize("hasAuthority('AI_ASSIST')")
    public AiTextDto summary(@PathVariable UUID id) {
        return ticketAi.summarize(id, currentUser.require());
    }

    @PostMapping("/tickets/{id}/suggest-reply")
    @PreAuthorize("hasAuthority('AI_ASSIST')")
    public AiTextDto suggestReply(@PathVariable UUID id) {
        return ticketAi.suggestReply(id, currentUser.require());
    }

    @PostMapping("/search/interpret")
    @PreAuthorize("hasAuthority('AI_ASSIST')")
    public void interpretSearch() {
        throw ApiException.aiUnavailable("AI search is not available in this version yet.");
    }
}
