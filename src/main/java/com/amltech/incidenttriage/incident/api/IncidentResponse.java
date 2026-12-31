package com.amltech.incidenttriage.incident.api;

import com.amltech.incidenttriage.incident.domain.Environment;
import com.amltech.incidenttriage.incident.domain.IncidentCategory;
import com.amltech.incidenttriage.incident.domain.IncidentPriority;
import com.amltech.incidenttriage.incident.domain.IncidentSeverity;
import com.amltech.incidenttriage.incident.domain.IncidentSource;
import com.amltech.incidenttriage.incident.domain.IncidentStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Persisted incident representation exposed by the REST API. */
public record IncidentResponse(
		UUID incidentId,
		String externalReference,
		String title,
		String description,
		IncidentSource source,
		String applicationName,
		String affectedService,
		Environment environment,
		IncidentCategory category,
		IncidentSeverity severity,
		IncidentPriority priority,
		IncidentStatus status,
		Instant detectedAt,
		Instant createdAt,
		Instant updatedAt,
		String assignedTeam,
		String correlationId,
		List<IncidentEvidenceResponse> evidence
) {}
