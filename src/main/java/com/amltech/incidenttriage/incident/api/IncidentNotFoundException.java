package com.amltech.incidenttriage.incident.api;

import java.util.UUID;

/** Safe API exception for an unknown incident. */
public class IncidentNotFoundException extends RuntimeException {

	private final UUID incidentId;

	/** Creates a not-found exception for the requested incident ID. */
	public IncidentNotFoundException(UUID incidentId) {
		super("Incident was not found");
		this.incidentId = incidentId;
	}

	/** Returns the requested incident identifier. */
	public UUID incidentId() {
		return incidentId;
	}
}
