package com.amltech.incidenttriage.messaging.outbox;

import java.time.Instant;
import java.util.UUID;

/** A durable outbox row claimed for one bounded publication attempt. */
public record OutboxClaim(
		UUID id,
		UUID claimToken,
		String aggregateType,
		UUID aggregateId,
		String eventType,
		String payload,
		Instant occurredAt,
		int publishAttempts
) {
}
