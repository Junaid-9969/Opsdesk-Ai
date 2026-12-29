package com.opsdesk.kb.api;

import java.util.UUID;

/** The text of a published article, for grounding AI answers. Never includes draft or staff-only content for a viewer who may not read it. */
public record KbArticleText(UUID id, String title, String summary, String content) {}
