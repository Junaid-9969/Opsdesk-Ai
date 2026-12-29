package com.opsdesk.common.web;

/** The versioned base path. Controllers write {@code @RequestMapping(ApiPaths.BASE + "/tickets")}. */
public final class ApiPaths {

    public static final String BASE = "/api/v1";

    private ApiPaths() {}
}
