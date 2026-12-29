package com.opsdesk.admin.teams;

import com.opsdesk.admin.teams.dto.TeamDto;
import com.opsdesk.admin.teams.dto.TeamMemberDto;
import com.opsdesk.admin.teams.dto.TeamMembersUpdateRequest;
import com.opsdesk.admin.teams.dto.TeamUpsertRequest;
import com.opsdesk.common.ref.TeamRef;
import com.opsdesk.common.web.ApiPaths;
import com.opsdesk.security.CurrentUser;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(ApiPaths.BASE + "/teams")
@Tag(name = "Teams")
public class TeamController {

    private final TeamAdminService service;
    private final CurrentUser currentUser;

    public TeamController(TeamAdminService service, CurrentUser currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('TEAM_VIEW')")
    public List<TeamDto> list() {
        return service.list(currentUser.require());
    }

    @GetMapping("/directory")
    @PreAuthorize("hasAuthority('TEAM_VIEW')")
    public List<TeamRef> directory() {
        return service.directory();
    }

    @GetMapping("/{id}/members")
    @PreAuthorize("hasAuthority('TEAM_VIEW')")
    public List<TeamMemberDto> members(@PathVariable UUID id) {
        return service.members(id, currentUser.require());
    }

    @PostMapping
    @PreAuthorize("hasAuthority('TEAM_MANAGE')")
    public ResponseEntity<TeamDto> create(@Valid @RequestBody TeamUpsertRequest request) {
        TeamDto created = service.create(currentUser.require(), request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .location(URI.create(ApiPaths.BASE + "/teams/" + created.id()))
                .body(created);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('TEAM_MANAGE')")
    public TeamDto update(@PathVariable UUID id, @Valid @RequestBody TeamUpsertRequest request) {
        return service.update(currentUser.require(), id, request);
    }

    @PutMapping("/{id}/members")
    @PreAuthorize("hasAuthority('TEAM_MANAGE')")
    public List<TeamMemberDto> replaceMembers(@PathVariable UUID id, @Valid @RequestBody TeamMembersUpdateRequest request) {
        return service.replaceMembers(currentUser.require(), id, request);
    }
}
