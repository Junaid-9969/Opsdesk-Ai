package com.opsdesk.testsupport;

import com.opsdesk.security.AppUser;
import com.opsdesk.security.Permission;
import com.opsdesk.security.Role;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Builds {@link AppUser} principals for unit tests. */
public final class Users {

    private Users() {}

    public static AppUser of(String name, Role... roles) {
        return new AppUser(UUID.randomUUID(), name.toLowerCase() + "@example.com", name, null, true, false,
                List.of(roles), Set.of(), Set.of(), Set.of());
    }

    public static AppUser inTeam(String name, UUID teamId, boolean lead, Role... roles) {
        return new AppUser(UUID.randomUUID(), name.toLowerCase() + "@example.com", name, null, true, false,
                List.of(roles), Set.of(), Set.of(teamId), lead ? Set.of(teamId) : Set.of());
    }

    public static AppUser withExtra(String name, Permission extra, Role... roles) {
        return new AppUser(UUID.randomUUID(), name.toLowerCase() + "@example.com", name, null, true, false,
                List.of(roles), Set.of(extra), Set.of(), Set.of());
    }

    public static AppUser withId(UUID id, String name, Role... roles) {
        return new AppUser(id, name.toLowerCase() + "@example.com", name, null, true, false,
                List.of(roles), Set.of(), Set.of(), Set.of());
    }
}
