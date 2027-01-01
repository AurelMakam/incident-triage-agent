package com.amltech.incidenttriage.messaging.outbox;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Persists transactional outbox events without publishing them. */
public interface OutboxRepository {

	/** Inserts one unpublished event in the caller's current transaction. */
	void insert(UUID eventId, String aggregateType, UUID aggregateId,
			String eventType, String payloadJson, Instant occurredAt);

	/** Claims a bounded set of due rows in a short database transaction. */
	List<OutboxClaim> claimDue(int batchSize, Duration leaseDuration, int maxAttempts);

	/** Conditionally marks a claimed row published. */
	boolean markPublished(UUID id, UUID claimToken);

	/** Conditionally schedules or terminally fails a claimed row after a retry. */
	boolean markRetry(UUID id, UUID claimToken, Instant nextAttemptAt,
			String failureCode, String lastError, int maxAttempts);

	/** Conditionally marks a claimed row terminally failed. */
	boolean markFailed(UUID id, UUID claimToken, String failureCode, String lastError);

	/** Recovers expired exhausted claims to a visible terminal failed state. */
	int recoverExpiredOrExhausted(int maxAttempts);
}
