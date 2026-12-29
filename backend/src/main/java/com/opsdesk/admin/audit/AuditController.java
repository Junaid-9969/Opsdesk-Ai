package com.opsdesk.admin.audit;

import com.opsdesk.audit.AuditEventDto;
import com.opsdesk.common.web.ApiPaths;
import com.opsdesk.common.web.PageResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpHeaders;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(ApiPaths.BASE + "/audit/events")
@Tag(name = "Audit")
public class AuditController {

    private final AuditSearchService service;

    public AuditController(AuditSearchService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('AUDIT_VIEW')")
    public PageResponse<AuditEventDto> search(@ModelAttribute AuditSearchParams params) {
        return service.search(params);
    }

    /**
     * CSV download. Only the auditor role has AUDIT_EXPORT (separation of duties: administrators change the system, the
     * auditor reviews and exports the trail). The export is written to the audit trail before the first byte is sent.
     */
    @GetMapping("/export.csv")
    @PreAuthorize("hasAuthority('AUDIT_EXPORT')")
    public void export(@ModelAttribute AuditSearchParams params, HttpServletResponse response) throws IOException {
        AuditSearchService.ExportPlan plan = service.prepareExport(params);
        response.setContentType("text/csv; charset=UTF-8");
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + plan.fileName() + "\"");
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        Writer writer = new OutputStreamWriter(response.getOutputStream(), StandardCharsets.UTF_8);
        service.writeCsv(plan, writer);
        writer.flush();
    }
}
