package com.opsdesk.users;

/** Accounts are never deleted (history keeps its author); they are disabled instead. */
public enum UserStatus {
    ACTIVE,
    DISABLED
}
