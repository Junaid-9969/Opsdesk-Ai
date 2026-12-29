package com.opsdesk.admin.users;

import com.opsdesk.admin.users.dto.AdminUserDto;
import com.opsdesk.admin.users.dto.CreateUserRequest;
import com.opsdesk.admin.users.dto.ResetPasswordRequest;
import com.opsdesk.admin.users.dto.UpdateUserRequest;
import com.opsdesk.admin.users.dto.UserSearchParams;
import com.opsdesk.common.web.ApiPaths;
import com.opsdesk.common.web.PageResponse;
import com.opsdesk.security.CurrentUser;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(ApiPaths.BASE + "/admin/users")
@Tag(name = "Admin: users")
@PreAuthorize("hasAuthority('USER_MANAGE')")
public class UserAdminController {

    private final UserAdminService service;
    private final CurrentUser currentUser;

    public UserAdminController(UserAdminService service, CurrentUser currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    @GetMapping
    public PageResponse<AdminUserDto> search(@ModelAttribute UserSearchParams params) {
        return service.search(params);
    }

    @PostMapping
    public ResponseEntity<AdminUserDto> create(@Valid @RequestBody CreateUserRequest request) {
        AdminUserDto created = service.create(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .location(URI.create(ApiPaths.BASE + "/admin/users/" + created.id()))
                .body(created);
    }

    @GetMapping("/{id}")
    public AdminUserDto get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PutMapping("/{id}")
    public AdminUserDto update(@PathVariable UUID id, @Valid @RequestBody UpdateUserRequest request) {
        return service.update(currentUser.requireId(), id, request);
    }

    @PostMapping("/{id}/reset-password")
    public ResponseEntity<Void> resetPassword(@PathVariable UUID id, @Valid @RequestBody ResetPasswordRequest request) {
        service.resetPassword(id, request);
        return ResponseEntity.noContent().build();
    }
}
