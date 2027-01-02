package com.amltech.incidenttriage.messaging.inbox;

import java.util.UUID;

/** Result of conflict-safe Inbox reservation for one consumer/event pair. */
public record InboxReservation(
		InboxReservationType type,
		InboxOutcome outcome,
		String eventType,
		String envelopeFingerprint,
		UUID incidentId
) {

	/** Whether this caller won the reservation and should continue. */
	public boolean inserted() {
		return type == InboxReservationType.INSERTED;
	}

	/** Whether a matching reservation already existed. */
	public boolean duplicate() {
		return type == InboxReservationType.DUPLICATE;
	}
}
