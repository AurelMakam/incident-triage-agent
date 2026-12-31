package com.amltech.incidenttriage.messaging.event;

import java.time.Instant;
import java.util.UUID;

/**
 * Common versioned event envelope used by transactional outbox events.
 *
 * @param eventId stable event identifier
 * @param eventType stable event name
 * @param eventVersion event schema version
 * @param occurredAt event creation timestamp
 * @param producer producing application identifier
 * @param aggregateType aggregate entity type
 * @param aggregateId aggregate entity identifier
 * @param correlationId workflow correlation identifier
 * @param causationId identifier of the event or command that caused this event
 * @param payload event-specific payload
 * @param <T> payload type
 */
public record EventEnvelope<T>(
		UUID eventId,
		String eventType,
		int eventVersion,
		Instant occurredAt,
		String producer,
		String aggregateType,
		UUID aggregateId,
		String correlationId,
		UUID causationId,
		T payload
) {
}
