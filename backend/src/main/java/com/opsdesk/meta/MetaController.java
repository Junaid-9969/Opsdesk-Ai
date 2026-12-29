package com.opsdesk.meta;

import com.opsdesk.common.limits.AllowedUploads;
import com.opsdesk.common.limits.Limits;
import com.opsdesk.common.web.ApiPaths;
import com.opsdesk.config.OpsDeskProperties;
import com.opsdesk.security.PasswordPolicy;
import com.opsdesk.settings.AppSettingsService;
import com.opsdesk.settings.SettingKeys;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** {@code GET /api/v1/meta/config}: public, read-only, contains no secrets. */
@RestController
@RequestMapping(ApiPaths.BASE + "/meta")
public class MetaController {

    private final OpsDeskProperties properties;
    private final AppSettingsService settings;
    private final PasswordPolicy passwordPolicy;
    private final ObjectProvider<BuildProperties> buildProperties;

    public MetaController(OpsDeskProperties properties, AppSettingsService settings, PasswordPolicy passwordPolicy,
                          ObjectProvider<BuildProperties> buildProperties) {
        this.properties = properties;
        this.settings = settings;
        this.passwordPolicy = passwordPolicy;
        this.buildProperties = buildProperties;
    }

    @GetMapping("/config")
    public ResponseEntity<AppConfigDto> config() {
        BuildProperties build = buildProperties.getIfAvailable();
        OpsDeskProperties.Storage storage = properties.storage();
        AppConfigDto body = new AppConfigDto(
                settings.get(SettingKeys.ORGANIZATION_NAME),
                build != null ? build.getVersion() : "dev",
                new AppConfigDto.Upload(storage.maxFileSize().toBytes(), AllowedUploads.extensions(), storage.maxFilesPerRequest()),
                new AppConfigDto.Limits(Limits.TITLE_MAX, Limits.DESCRIPTION_MAX, Limits.COMMENT_MAX, Limits.RESOLUTION_SUMMARY_MAX),
                new AppConfigDto.PasswordPolicy(passwordPolicy.minLength(), PasswordPolicy.MAX_BYTES, passwordPolicy.description()),
                new AppConfigDto.Workflow(settings.getInt(SettingKeys.REOPEN_WINDOW_DAYS),
                        settings.getInt(SettingKeys.AUTO_CLOSE_AFTER_DAYS)),
                ApiPaths.BASE + "/ws");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}
