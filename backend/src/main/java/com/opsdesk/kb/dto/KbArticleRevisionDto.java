package com.opsdesk.kb.dto;

import com.opsdesk.common.ref.UserRef;
import java.time.Instant;

public record KbArticleRevisionDto(int version, String title, String summary, String content, String changeNote,
                                   UserRef editor, Instant createdAt) {}
