package com.opsdesk.common.ref;

import java.util.UUID;

/** A compact reference to a person. {@code email} is null unless the viewer is support staff or a user administrator. */
public record UserRef(UUID id, String displayName, String email) {}
