package com.amltech.incidenttriage.incident.api;

import com.amltech.incidenttriage.incident.domain.EvidenceType;
import java.time.Instant;
import java.util.UUID;

/** Persisted evidence-reference representation exposed by the REST API. */
public record IncidentEvidenceResponse(
		UUID evidenceId,
		EvidenceType type,
		String sourceSystem,
		String resourceReference,
		String description,
		Instant observedAt,
		String contentHash
) {}
