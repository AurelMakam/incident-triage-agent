package com.amltech.incidenttriage.messaging.outbox;

import java.time.Instant;
import java.util.UUID;

/** Persists transactional outbox events without publishing them. */
public interface OutboxRepository {

	/** Inserts one unpublished event in the caller's current transaction. */
	void insert(UUID eventId, String aggregateType, UUID aggregateId,
			String eventType, String payloadJson, Instant occurredAt);
}
