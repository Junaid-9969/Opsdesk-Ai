package com.opsdesk.common.limits;

/**
 * Input limits that the API enforces with Bean Validation and that the UI mirrors through GET /meta/config.
 * One place, so the backend and the frontend can never disagree about "how long may a title be".
 */
public final class Limits {

    public static final int TITLE_MIN = 5;
    public static final int TITLE_MAX = 200;
    public static final int DESCRIPTION_MIN = 10;
    public static final int DESCRIPTION_MAX = 10_000;
    public static final int COMMENT_MAX = 5_000;
    public static final int RESOLUTION_SUMMARY_MAX = 2_000;
    public static final int REASON_MAX = 500;
    public static final int TAGS_MAX_COUNT = 8;
    public static final int TAG_MIN_LENGTH = 2;
    public static final int TAG_MAX_LENGTH = 30;
    public static final int PASSWORD_MAX = 128;

    private Limits() {}
}
