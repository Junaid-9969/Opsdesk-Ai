package com.opsdesk.tickets.event;

import java.time.Instant;
import java.util.UUID;

/**
 * Something that happened to a ticket. The tickets module publishes these with
 * {@code ApplicationEventPublisher.publishEvent(...)} <em>inside</em> the transaction that made the change.
 *
 * <p>Other modules react, they are never called directly:
 * <ul>
 *   <li>{@code @EventListener} runs synchronously in the same transaction: use it when the reaction must commit or roll back
 *       together with the change (SLA clocks, notification rows).
 *   <li>{@code @TransactionalEventListener} (default phase AFTER_COMMIT) runs once the change is durable: use it for
 *       side effects that must never describe a rolled-back change (WebSocket pushes, e-mail).
 * </ul>
 */
public interface TicketDomainEvent {

    TicketRef ticket();

    /** The user who caused the change; null when the system did (SLA scheduler, auto-close). */
    UUID actorId();

    Instant occurredAt();
}
