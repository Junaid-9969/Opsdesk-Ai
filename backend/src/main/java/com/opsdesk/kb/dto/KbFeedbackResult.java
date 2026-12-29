package com.opsdesk.kb.dto;

/** {@code myFeedback} is "HELPFUL", "NOT_HELPFUL" or null. */
public record KbFeedbackResult(int helpfulCount, int notHelpfulCount, String myFeedback) {}
