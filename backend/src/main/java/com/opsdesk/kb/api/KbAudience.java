package com.opsdesk.kb.api;

/** ALL: every signed-in user may read the article. STAFF: only support staff (KB_VIEW_STAFF). */
public enum KbAudience {
    ALL,
    STAFF
}
