package com.opsdesk.admin.api;

/** Current system status, for the administrator dashboard. Implemented by the admin module. */
public interface SystemStatusProvider {

    SystemStatusDto current();
}
