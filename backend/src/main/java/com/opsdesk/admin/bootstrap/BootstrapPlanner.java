package com.opsdesk.admin.bootstrap;

/**
 * Decides what the start-up administrator bootstrap does. It creates the very first administrator from environment
 * configuration, and only when the system has none: an existing installation is never touched, and a leftover password
 * in the environment of a running system changes nothing.
 */
public final class BootstrapPlanner {

    public enum Decision {
        /** Neither e-mail nor password configured: nothing to do (the normal case after the first start). */
        NOT_CONFIGURED,
        /** Only one of the two is set; the operator probably made a mistake, so this is reported. */
        INCOMPLETE,
        /** An active administrator exists already. */
        ADMIN_EXISTS,
        /** The configured e-mail belongs to an account that is not an active administrator; it is left alone. */
        EMAIL_TAKEN,
        CREATE
    }

    private BootstrapPlanner() {}

    public static Decision decide(String email, String password, long activeAdminCount, boolean emailExists) {
        boolean hasEmail = email != null && !email.isBlank();
        boolean hasPassword = password != null && !password.isBlank();
        if (!hasEmail && !hasPassword) {
            return Decision.NOT_CONFIGURED;
        }
        if (!hasEmail || !hasPassword) {
            return Decision.INCOMPLETE;
        }
        if (activeAdminCount > 0) {
            return Decision.ADMIN_EXISTS;
        }
        if (emailExists) {
            return Decision.EMAIL_TAKEN;
        }
        return Decision.CREATE;
    }
}
