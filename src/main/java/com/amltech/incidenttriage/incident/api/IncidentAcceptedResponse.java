package com.amltech.incidenttriage.incident.api;

import com.amltech.incidenttriage.incident.domain.IncidentStatus;
import java.util.UUID;

/** Response returned after an incident is durably accepted. */
public record IncidentAcceptedResponse(
		UUID incidentId,
		IncidentStatus status,
		String message
) {}
