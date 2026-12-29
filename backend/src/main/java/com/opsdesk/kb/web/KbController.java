package com.opsdesk.kb.web;

import com.opsdesk.common.web.ApiPaths;
import com.opsdesk.common.web.PageResponse;
import com.opsdesk.kb.api.KbArticleSummaryDto;
import com.opsdesk.kb.dto.KbArticleDetailDto;
import com.opsdesk.kb.dto.KbArticleRevisionDto;
import com.opsdesk.kb.dto.KbArticleUpsertRequest;
import com.opsdesk.kb.dto.KbFeedbackRequest;
import com.opsdesk.kb.dto.KbFeedbackResult;
import com.opsdesk.kb.dto.KbSearchParams;
import com.opsdesk.kb.service.KbCommandService;
import com.opsdesk.kb.service.KbFeedbackService;
import com.opsdesk.kb.service.KbQueryService;
import com.opsdesk.security.CurrentUser;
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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The knowledge base. The annotations check the coarse permission; the services decide per article (author,
 * status, audience) and answer 404 for articles the caller may not read.
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/kb/articles")
@Tag(name = "Knowledge base")
public class KbController {

    private final KbQueryService queries;
    private final KbCommandService commands;
    private final KbFeedbackService feedback;
    private final CurrentUser currentUser;

    public KbController(KbQueryService queries, KbCommandService commands, KbFeedbackService feedback,
                        CurrentUser currentUser) {
        this.queries = queries;
        this.commands = commands;
        this.feedback = feedback;
        this.currentUser = currentUser;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('KB_VIEW')")
    public PageResponse<KbArticleSummaryDto> search(@ModelAttribute KbSearchParams params) {
        return queries.search(params, currentUser.require());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('KB_VIEW')")
    public KbArticleDetailDto get(@PathVariable UUID id) {
        return queries.get(id, currentUser.require());
    }

    @PostMapping
    @PreAuthorize("hasAuthority('KB_EDIT')")
    public ResponseEntity<KbArticleDetailDto> create(@Valid @RequestBody KbArticleUpsertRequest request) {
        KbArticleDetailDto created = commands.create(request, currentUser.require());
        return ResponseEntity.status(HttpStatus.CREATED)
                .location(URI.create(ApiPaths.BASE + "/kb/articles/" + created.id()))
                .body(created);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('KB_EDIT', 'KB_PUBLISH')")
    public KbArticleDetailDto update(@PathVariable UUID id, @Valid @RequestBody KbArticleUpsertRequest request) {
        return commands.update(id, request, currentUser.require());
    }

    @PostMapping("/{id}/publish")
    @PreAuthorize("hasAuthority('KB_PUBLISH')")
    public KbArticleDetailDto publish(@PathVariable UUID id) {
        return commands.publish(id, currentUser.require());
    }

    @PostMapping("/{id}/unpublish")
    @PreAuthorize("hasAuthority('KB_PUBLISH')")
    public KbArticleDetailDto unpublish(@PathVariable UUID id) {
        return commands.unpublish(id, currentUser.require());
    }

    @PostMapping("/{id}/archive")
    @PreAuthorize("hasAnyAuthority('KB_EDIT', 'KB_PUBLISH')")
    public KbArticleDetailDto archive(@PathVariable UUID id) {
        return commands.archive(id, currentUser.require());
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('KB_EDIT', 'KB_PUBLISH')")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        commands.delete(id, currentUser.require());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/revisions")
    @PreAuthorize("hasAuthority('KB_VIEW')")
    public List<KbArticleRevisionDto> revisions(@PathVariable UUID id) {
        return queries.revisions(id, currentUser.require());
    }

    @PutMapping("/{id}/feedback")
    @PreAuthorize("hasAuthority('KB_VIEW')")
    public KbFeedbackResult vote(@PathVariable UUID id, @Valid @RequestBody KbFeedbackRequest request) {
        return feedback.vote(id, request.helpful(), currentUser.require());
    }

    @DeleteMapping("/{id}/feedback")
    @PreAuthorize("hasAuthority('KB_VIEW')")
    public KbFeedbackResult withdrawVote(@PathVariable UUID id) {
        return feedback.withdraw(id, currentUser.require());
    }
}
