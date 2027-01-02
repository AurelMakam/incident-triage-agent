package com.amltech.incidenttriage.messaging.inbox;

/** Result of an atomic Inbox reservation attempt. */
public enum InboxReservationType {
	INSERTED,
	DUPLICATE,
	CONFLICT
}
