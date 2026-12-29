package com.opsdesk.sla.web;

import com.opsdesk.common.web.ApiPaths;
import com.opsdesk.sla.dto.BusinessCalendarDto;
import com.opsdesk.sla.dto.BusinessCalendarUpsertRequest;
import com.opsdesk.sla.dto.SlaPolicyDto;
import com.opsdesk.sla.dto.SlaPolicyUpsertRequest;
import com.opsdesk.sla.service.BusinessCalendarService;
import com.opsdesk.sla.service.SlaPolicyService;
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

/** SLA policies and business calendars: SLA_VIEW reads, SLA_MANAGE writes. */
@RestController
@RequestMapping(ApiPaths.BASE + "/sla")
@Tag(name = "SLA")
public class SlaController {

    private final SlaPolicyService policies;
    private final BusinessCalendarService calendars;

    public SlaController(SlaPolicyService policies, BusinessCalendarService calendars) {
        this.policies = policies;
        this.calendars = calendars;
    }

    @GetMapping("/policies")
    @PreAuthorize("hasAuthority('SLA_VIEW')")
    public List<SlaPolicyDto> policies() {
        return policies.list();
    }

    @PostMapping("/policies")
    @PreAuthorize("hasAuthority('SLA_MANAGE')")
    public ResponseEntity<SlaPolicyDto> createPolicy(@Valid @RequestBody SlaPolicyUpsertRequest request) {
        SlaPolicyDto created = policies.create(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .location(URI.create(ApiPaths.BASE + "/sla/policies/" + created.id()))
                .body(created);
    }

    @PutMapping("/policies/{id}")
    @PreAuthorize("hasAuthority('SLA_MANAGE')")
    public SlaPolicyDto updatePolicy(@PathVariable UUID id, @Valid @RequestBody SlaPolicyUpsertRequest request) {
        return policies.update(id, request);
    }

    @GetMapping("/calendars")
    @PreAuthorize("hasAuthority('SLA_VIEW')")
    public List<BusinessCalendarDto> calendars() {
        return calendars.list();
    }

    @PostMapping("/calendars")
    @PreAuthorize("hasAuthority('SLA_MANAGE')")
    public ResponseEntity<BusinessCalendarDto> createCalendar(@Valid @RequestBody BusinessCalendarUpsertRequest request) {
        BusinessCalendarDto created = calendars.create(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .location(URI.create(ApiPaths.BASE + "/sla/calendars/" + created.id()))
                .body(created);
    }

    @PutMapping("/calendars/{id}")
    @PreAuthorize("hasAuthority('SLA_MANAGE')")
    public BusinessCalendarDto updateCalendar(@PathVariable UUID id,
                                              @Valid @RequestBody BusinessCalendarUpsertRequest request) {
        return calendars.update(id, request);
    }
}
