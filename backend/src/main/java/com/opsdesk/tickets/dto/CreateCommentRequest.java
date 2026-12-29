package com.opsdesk.tickets.dto;

import com.opsdesk.common.limits.Limits;
import com.opsdesk.tickets.domain.CommentVisibility;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Body of {@code POST /tickets/{id}/comments}. {@code aiAssisted} says that the author started from an AI draft and
 * reviewed it; it is stored as given.
 */
public record CreateCommentRequest(
        @NotNull(message = "Write a comment.")
        @Size(min = 1, max = Limits.COMMENT_MAX,
                message = "The comment must be between 1 and " + Limits.COMMENT_MAX + " characters.")
        String body,
        @NotNull(message = "Choose who can read the comment.") CommentVisibility visibility,
        Boolean aiAssisted) {}
