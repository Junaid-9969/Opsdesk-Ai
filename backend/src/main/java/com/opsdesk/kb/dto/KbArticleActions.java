package com.opsdesk.kb.dto;

/** What the caller may do with this article right now (the UI shows buttons accordingly; the API checks again). */
public record KbArticleActions(boolean canEdit, boolean canPublish, boolean canArchive, boolean canDelete) {}
