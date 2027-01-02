package com.amltech.incidenttriage.messaging.inbox;

/** Durable Inbox reservation and completion outcome. */
public enum InboxOutcome {
	RESERVED,
	PROCESSED,
	SKIPPED
}
