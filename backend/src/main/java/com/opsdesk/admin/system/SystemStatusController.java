package com.opsdesk.admin.system;

import com.opsdesk.admin.api.SystemStatusDto;
import com.opsdesk.admin.api.SystemStatusProvider;
import com.opsdesk.common.web.ApiPaths;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(ApiPaths.BASE + "/admin/system")
@Tag(name = "Admin: system")
public class SystemStatusController {

    private final SystemStatusProvider provider;

    public SystemStatusController(SystemStatusProvider provider) {
        this.provider = provider;
    }

    @GetMapping("/status")
    @PreAuthorize("hasAuthority('SETTINGS_MANAGE')")
    public ResponseEntity<SystemStatusDto> status() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(provider.current());
    }
}
