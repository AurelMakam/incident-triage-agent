package com.amltech.incidenttriage.messaging.inbox;

import java.util.UUID;

/** Persists transactional Kafka consumer Inbox reservations and outcomes. */
public interface InboxRepository {

	/** Reserves or verifies one stable consumer/event pair. */
	InboxReservation reserve(String consumerName, UUID eventId, String eventType,
			String envelopeFingerprint, UUID incidentId);

	/** Marks an existing reservation processed or skipped in the caller transaction. */
	boolean complete(String consumerName, UUID eventId, InboxOutcome outcome, String lastError);
}
