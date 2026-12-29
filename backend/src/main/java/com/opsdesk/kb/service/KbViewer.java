package com.opsdesk.kb.service;

import com.opsdesk.security.AppUser;
import com.opsdesk.security.Permission;
import java.util.UUID;

/** What the knowledge-base rules need to know about the person asking. */
public record KbViewer(UUID id, boolean viewStaff, boolean edit, boolean publish) {

    public static KbViewer of(AppUser user) {
        return new KbViewer(user.getId(), user.has(Permission.KB_VIEW_STAFF), user.has(Permission.KB_EDIT),
                user.has(Permission.KB_PUBLISH));
    }
}
