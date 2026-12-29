package com.opsdesk.analytics.web;

import com.opsdesk.analytics.service.TicketReportService;
import com.opsdesk.common.web.ApiPaths;
import com.opsdesk.security.CurrentUser;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(ApiPaths.BASE + "/reports")
@Tag(name = "Reports")
public class ReportController {

    private final TicketReportService service;
    private final CurrentUser currentUser;

    public ReportController(TicketReportService service, CurrentUser currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    /**
     * CSV of the tickets created in a date range (UTC days, both ends inclusive; default the last 30 days). A team lead
     * gets the tickets of a team they lead; an administrator may also ask for the whole organisation. The export is
     * written to the audit trail before the first byte is sent.
     */
    @GetMapping("/tickets.csv")
    @PreAuthorize("hasAnyAuthority('ANALYTICS_TEAM', 'ANALYTICS_ORG')")
    public void tickets(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                        @RequestParam(required = false) UUID teamId,
                        HttpServletResponse response) throws IOException {
        TicketReportService.Plan plan = service.prepare(currentUser.require(), from, to, teamId);
        response.setContentType("text/csv; charset=UTF-8");
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + plan.fileName() + "\"");
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        Writer writer = new OutputStreamWriter(response.getOutputStream(), StandardCharsets.UTF_8);
        service.write(plan, writer);
        writer.flush();
    }
}
