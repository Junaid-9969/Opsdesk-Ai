package com.opsdesk.notifications.service;

import com.opsdesk.notifications.plan.LiveUpdate;
import java.util.List;

/**
 * Published by the dispatcher inside the ticket's transaction; handled by {@link NotificationDelivery} only after that
 * transaction committed, so nobody is ever told about a change that was rolled back.
 *
 * @param live may be null (nothing to refresh)
 */
public record NotificationsStored(List<StoredNotification> notifications, LiveUpdate live) {}
