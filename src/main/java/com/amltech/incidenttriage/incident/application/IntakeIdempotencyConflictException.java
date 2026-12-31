package com.amltech.incidenttriage.incident.application;

/** Indicates that an idempotency key was reused with a different request body. */
public class IntakeIdempotencyConflictException extends RuntimeException {

	/** Creates a conflict exception for the supplied idempotency key. */
	public IntakeIdempotencyConflictException(String idempotencyKey) {
		super("Idempotency key was reused with a different request body: " + idempotencyKey);
	}
}
