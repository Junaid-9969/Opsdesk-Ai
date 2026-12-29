package com.opsdesk.admin.categories;

import com.opsdesk.admin.categories.dto.CategoryDto;
import com.opsdesk.admin.categories.dto.CategoryUpsertRequest;
import com.opsdesk.common.web.ApiPaths;
import com.opsdesk.security.CurrentUser;
import com.opsdesk.tickets.domain.TicketType;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Categories")
public class CategoryController {

    private final CategoryAdminService service;
    private final CurrentUser currentUser;

    public CategoryController(CategoryAdminService service, CurrentUser currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    /** Active categories, for the "new ticket" form. */
    @GetMapping("/categories")
    @PreAuthorize("isAuthenticated()")
    public List<CategoryDto> active(@RequestParam(required = false) TicketType ticketType) {
        return service.listActive(ticketType, currentUser.require());
    }

    @GetMapping("/admin/categories")
    @PreAuthorize("hasAuthority('CATEGORY_MANAGE')")
    public List<CategoryDto> all() {
        return service.listAll(currentUser.require());
    }

    @PostMapping("/admin/categories")
    @PreAuthorize("hasAuthority('CATEGORY_MANAGE')")
    public ResponseEntity<CategoryDto> create(@Valid @RequestBody CategoryUpsertRequest request) {
        CategoryDto created = service.create(currentUser.require(), request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .location(URI.create(ApiPaths.BASE + "/admin/categories/" + created.id()))
                .body(created);
    }

    @PutMapping("/admin/categories/{id}")
    @PreAuthorize("hasAuthority('CATEGORY_MANAGE')")
    public CategoryDto update(@PathVariable UUID id, @Valid @RequestBody CategoryUpsertRequest request) {
        return service.update(currentUser.require(), id, request);
    }
}
