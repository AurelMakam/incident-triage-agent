package com.amltech.incidenttriage.incident.api;

import java.util.List;

/** Stable paginated API representation for incident search. */
public record IncidentPageResponse(
		List<IncidentResponse> content,
		int page,
		int size,
		long totalElements,
		int totalPages,
		String sort
) {}
