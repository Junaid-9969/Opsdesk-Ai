package com.opsdesk.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Metadata for the OpenAPI document (served at /v3/api-docs and /swagger-ui.html in the dev profile only). */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI opsDeskOpenApi(ObjectProvider<BuildProperties> buildProperties) {
        BuildProperties build = buildProperties.getIfAvailable();
        String version = build != null ? build.getVersion() : "dev";
        return new OpenAPI()
                .info(new Info()
                        .title("OpsDesk AI API")
                        .version(version)
                        .description("""
                                REST API of the OpsDesk AI service desk. All endpoints live under /api/v1.

                                Authentication uses a server-side session in the HttpOnly cookie OPSDESK_SESSION. \
                                Every state-changing request (POST, PUT, PATCH, DELETE) must carry the CSRF token: \
                                call GET /api/v1/auth/csrf once, then send the value of the XSRF-TOKEN cookie in \
                                the X-XSRF-TOKEN header. Errors always use the ApiError JSON shape."""))
                .components(new Components()
                        .addSecuritySchemes("session", new SecurityScheme()
                                .type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.COOKIE)
                                .name("OPSDESK_SESSION")))
                .addSecurityItem(new SecurityRequirement().addList("session"));
    }
}
