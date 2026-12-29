package com.opsdesk.ai.web;

import com.opsdesk.ai.dto.AiAdminConfigDto;
import com.opsdesk.ai.dto.AiAdminConfigUpdate;
import com.opsdesk.ai.service.AiAvailabilityService;
import com.opsdesk.common.web.ApiPaths;
import com.opsdesk.security.CurrentUser;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The administrators' AI switches. Provider credentials are never edited or shown here: they come from the environment. */
@RestController
@RequestMapping(ApiPaths.BASE + "/admin/ai/config")
@Tag(name = "AI administration")
public class AiAdminController {

    private final AiAvailabilityService availability;
    private final CurrentUser currentUser;

    public AiAdminController(AiAvailabilityService availability, CurrentUser currentUser) {
        this.availability = availability;
        this.currentUser = currentUser;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('AI_CONFIGURE')")
    public AiAdminConfigDto get() {
        return availability.config();
    }

    @PutMapping
    @PreAuthorize("hasAuthority('AI_CONFIGURE')")
    public AiAdminConfigDto update(@Valid @RequestBody AiAdminConfigUpdate update) {
        return availability.update(update, currentUser.require().getId());
    }
}
