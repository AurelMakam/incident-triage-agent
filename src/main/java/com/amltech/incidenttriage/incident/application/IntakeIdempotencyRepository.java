package com.amltech.incidenttriage.incident.application;

import java.util.Optional;
import java.util.UUID;

/** Persistence operations for stable incident-intake idempotency. */
public interface IntakeIdempotencyRepository {

	/** Attempts an atomic insert and returns true only for the winning request. */
	boolean tryInsert(String scope, String idempotencyKey, String fingerprint,
			UUID incidentId, UUID eventId);

	/** Finds an existing scoped idempotency record. */
	Optional<IntakeIdempotencyRecord> find(String scope, String idempotencyKey);

	/** Stored idempotency record used for replay/conflict decisions. */
	record IntakeIdempotencyRecord(
			String fingerprint,
			UUID incidentId,
			UUID eventId
	) {}
}
