package com.opsdesk.tickets.web;

import com.opsdesk.common.web.ApiPaths;
import com.opsdesk.common.web.PageResponse;
import com.opsdesk.idempotency.IdempotencyService;
import com.opsdesk.security.CurrentUser;
import com.opsdesk.tickets.api.TicketSummaryDto;
import com.opsdesk.tickets.dto.AssignRequest;
import com.opsdesk.tickets.dto.CreateCommentRequest;
import com.opsdesk.tickets.dto.CreateTicketRequest;
import com.opsdesk.tickets.dto.LinkTicketRequest;
import com.opsdesk.tickets.dto.TicketComment;
import com.opsdesk.tickets.dto.TicketDetail;
import com.opsdesk.tickets.dto.TicketEvent;
import com.opsdesk.tickets.dto.TicketSearchParams;
import com.opsdesk.tickets.dto.TransitionRequest;
import com.opsdesk.tickets.dto.UpdateTicketRequest;
import com.opsdesk.tickets.service.TicketCommandService;
import com.opsdesk.tickets.service.TicketReadService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Tickets. The method security below is the coarse gate (does the caller hold the permission at all?); the services
 * make the fine decision for the one ticket (is it visible to the caller, may the caller change it, is the transition
 * legal) and answer 404 for tickets the caller may not see.
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/tickets")
@Tag(name = "Tickets")
public class TicketController {

    static final String VIEW = "hasAnyAuthority('TICKET_VIEW_OWN', 'TICKET_VIEW_TEAM', 'TICKET_VIEW_ALL')";
    static final String REPLAYED_HEADER = "Idempotency-Replayed";

    private final TicketReadService read;
    private final TicketCommandService commands;
    private final CurrentUser currentUser;

    public TicketController(TicketReadService read, TicketCommandService commands, CurrentUser currentUser) {
        this.read = read;
        this.commands = commands;
        this.currentUser = currentUser;
    }

    @GetMapping
    @PreAuthorize(VIEW)
    public PageResponse<TicketSummaryDto> list(@ModelAttribute TicketSearchParams params) {
        return read.search(currentUser.require(), params);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('TICKET_CREATE')")
    public ResponseEntity<TicketDetail> create(
            @Valid @RequestBody CreateTicketRequest request,
            @RequestHeader(value = IdempotencyService.HEADER, required = false) String idempotencyKey) {
        TicketCommandService.Outcome<TicketDetail> outcome =
                commands.create(currentUser.require(), request, idempotencyKey);
        ResponseEntity.BodyBuilder response = ResponseEntity.status(HttpStatus.CREATED)
                .location(URI.create(ApiPaths.BASE + "/tickets/" + outcome.value().id()));
        if (outcome.replayed()) {
            response.header(REPLAYED_HEADER, "true");
        }
        return response.body(outcome.value());
    }

    @GetMapping("/{id}")
    @PreAuthorize(VIEW)
    public TicketDetail get(@PathVariable UUID id) {
        return read.detail(id, currentUser.require());
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasAuthority('TICKET_EDIT')")
    public TicketDetail update(@PathVariable UUID id, @Valid @RequestBody UpdateTicketRequest request) {
        return commands.update(currentUser.require(), id, request);
    }

    @PostMapping("/{id}/transitions")
    @PreAuthorize("hasAnyAuthority('TICKET_VIEW_OWN', 'TICKET_TRANSITION')")
    public TicketDetail transition(@PathVariable UUID id, @Valid @RequestBody TransitionRequest request) {
        return commands.transition(currentUser.require(), id, request);
    }

    @PostMapping("/{id}/assignment")
    @PreAuthorize("hasAuthority('TICKET_ASSIGN_TEAM')")
    public TicketDetail assign(@PathVariable UUID id, @Valid @RequestBody AssignRequest request) {
        return commands.assign(currentUser.require(), id, request);
    }

    @PostMapping("/{id}/accept")
    @PreAuthorize("hasAuthority('TICKET_ASSIGN_SELF')")
    public TicketDetail accept(@PathVariable UUID id) {
        return commands.accept(currentUser.require(), id);
    }

    @GetMapping("/{id}/comments")
    @PreAuthorize(VIEW)
    public List<TicketComment> comments(@PathVariable UUID id) {
        return read.comments(id, currentUser.require());
    }

    @PostMapping("/{id}/comments")
    @PreAuthorize("hasAnyAuthority('TICKET_COMMENT_PUBLIC', 'TICKET_COMMENT_INTERNAL')")
    public ResponseEntity<TicketComment> addComment(
            @PathVariable UUID id,
            @Valid @RequestBody CreateCommentRequest request,
            @RequestHeader(value = IdempotencyService.HEADER, required = false) String idempotencyKey) {
        TicketCommandService.Outcome<TicketComment> outcome =
                commands.addComment(currentUser.require(), id, request, idempotencyKey);
        ResponseEntity.BodyBuilder response = ResponseEntity.status(HttpStatus.CREATED);
        if (outcome.replayed()) {
            response.header(REPLAYED_HEADER, "true");
        }
        return response.body(outcome.value());
    }

    @GetMapping("/{id}/events")
    @PreAuthorize(VIEW)
    public List<TicketEvent> events(@PathVariable UUID id) {
        return read.events(id, currentUser.require());
    }

    @PostMapping("/{id}/links")
    @PreAuthorize("hasAuthority('TICKET_EDIT')")
    public TicketDetail addLink(@PathVariable UUID id, @Valid @RequestBody LinkTicketRequest request) {
        return commands.addLink(currentUser.require(), id, request);
    }

    @DeleteMapping("/{id}/links/{relatedTicketId}")
    @PreAuthorize("hasAuthority('TICKET_EDIT')")
    public ResponseEntity<Void> removeLink(@PathVariable UUID id, @PathVariable UUID relatedTicketId) {
        commands.removeLink(currentUser.require(), id, relatedTicketId);
        return ResponseEntity.noContent().build();
    }
}
