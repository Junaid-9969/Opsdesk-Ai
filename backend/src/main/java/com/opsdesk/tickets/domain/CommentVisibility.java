package com.opsdesk.tickets.domain;

/** PUBLIC is visible to the requester; INTERNAL is a staff-only note and is never sent to a requester or an AI prompt for one. */
public enum CommentVisibility {
    PUBLIC,
    INTERNAL
}
