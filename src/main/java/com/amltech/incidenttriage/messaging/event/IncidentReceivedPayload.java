package com.amltech.incidenttriage.messaging.event;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Payload for an incident.received event.
 *
 * @param incidentId accepted incident identifier
 * @param source incident source
 * @param environment incident environment
 * @param applicationName optional application name
 * @param affectedService optional affected service
 * @param detectedAt optional detection timestamp
 * @param evidenceReferenceIds unique evidence identifiers
 */
public record IncidentReceivedPayload(
		UUID incidentId,
		String source,
		String environment,
		String applicationName,
		String affectedService,
		Instant detectedAt,
		List<UUID> evidenceReferenceIds
) {

	public IncidentReceivedPayload {
		if (incidentId == null) {
			throw new IllegalArgumentException("incidentId must not be null");
		}
		if (source == null || source.isBlank()) {
			throw new IllegalArgumentException("source must not be blank");
		}
		if (environment == null || environment.isBlank()) {
			throw new IllegalArgumentException("environment must not be blank");
		}
		if (evidenceReferenceIds == null) {
			evidenceReferenceIds = List.of();
		} else {
			evidenceReferenceIds = List.copyOf(evidenceReferenceIds);
		}
		if (evidenceReferenceIds.stream().distinct().count() != evidenceReferenceIds.size()) {
			throw new IllegalArgumentException("evidenceReferenceIds must contain unique values");
		}
	}
}
