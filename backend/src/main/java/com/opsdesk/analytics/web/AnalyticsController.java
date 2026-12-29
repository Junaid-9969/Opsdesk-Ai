package com.opsdesk.analytics.web;

import com.opsdesk.analytics.dto.AdminDashboard;
import com.opsdesk.analytics.dto.AgentDashboard;
import com.opsdesk.analytics.dto.AuditorDashboard;
import com.opsdesk.analytics.dto.EmployeeDashboard;
import com.opsdesk.analytics.dto.TeamAnalytics;
import com.opsdesk.analytics.service.AnalyticsService;
import com.opsdesk.common.web.ApiPaths;
import com.opsdesk.security.CurrentUser;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * One dashboard per role. All figures are computed from the database on every request (no caches, nothing precomputed),
 * and each endpoint narrows the data to what the caller may see; see docs/metrics.md.
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/analytics")
@Tag(name = "Analytics")
public class AnalyticsController {

    private final AnalyticsService service;
    private final CurrentUser currentUser;

    public AnalyticsController(AnalyticsService service, CurrentUser currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    @GetMapping("/employee")
    @PreAuthorize("hasAuthority('ANALYTICS_PERSONAL')")
    public EmployeeDashboard employee() {
        return service.employee(currentUser.require());
    }

    @GetMapping("/agent")
    @PreAuthorize("hasAuthority('TICKET_VIEW_TEAM')")
    public AgentDashboard agent() {
        return service.agent(currentUser.require());
    }

    @GetMapping("/team")
    @PreAuthorize("hasAnyAuthority('ANALYTICS_TEAM', 'ANALYTICS_ORG')")
    public TeamAnalytics team(@RequestParam(required = false) UUID teamId,
                              @RequestParam(required = false) Integer days) {
        return service.team(currentUser.require(), teamId, days);
    }

    @GetMapping("/admin")
    @PreAuthorize("hasAuthority('ANALYTICS_ORG')")
    public AdminDashboard admin(@RequestParam(required = false) Integer days) {
        return service.admin(currentUser.require(), days);
    }

    @GetMapping("/auditor")
    @PreAuthorize("hasAuthority('AUDIT_VIEW')")
    public AuditorDashboard auditor() {
        return service.auditor(currentUser.require());
    }
}
