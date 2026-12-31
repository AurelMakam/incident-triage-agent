package com.amltech.incidenttriage.incident.application;

import com.amltech.incidenttriage.incident.domain.IncidentStatus;
import java.util.UUID;

/** Result returned from an incident intake attempt. */
public record IncidentIntakeResult(
		UUID incidentId,
		IncidentStatus status,
		boolean replayed,
		String message
) {
	/** Creates an accepted result for a newly persisted or replayed intake. */
	public static IncidentIntakeResult accepted(UUID incidentId, boolean replayed) {
		return new IncidentIntakeResult(
				incidentId,
				IncidentStatus.OPEN,
				replayed,
				"Incident accepted for asynchronous triage."
		);
	}
}
