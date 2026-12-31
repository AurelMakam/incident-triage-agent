package com.amltech.incidenttriage.incident.application;

import com.amltech.incidenttriage.incident.domain.Environment;
import com.amltech.incidenttriage.incident.domain.EvidenceType;
import com.amltech.incidenttriage.incident.domain.IncidentSource;
import java.time.Instant;
import java.util.List;

/**
 * Application command for one incident intake request.
 *
 * @param idempotencyKey caller-supplied stable intake key
 * @param correlationId workflow correlation identifier
 * @param externalReference optional source-system incident reference
 * @param title required incident title
 * @param description optional incident description
 * @param source required incident source
 * @param applicationName optional application name
 * @param affectedService optional affected service
 * @param environment optional environment
 * @param detectedAt optional detected time
 * @param evidence optional evidence references
 */
public record IncidentIntakeCommand(
		String idempotencyKey,
		String correlationId,
		String externalReference,
		String title,
		String description,
		IncidentSource source,
		String applicationName,
		String affectedService,
		Environment environment,
		Instant detectedAt,
		List<EvidenceCommand> evidence
) {
	public IncidentIntakeCommand {
		if (idempotencyKey == null || idempotencyKey.isBlank()) {
			throw new IllegalArgumentException("idempotencyKey must not be blank");
		}
		if (correlationId == null || correlationId.isBlank()) {
			throw new IllegalArgumentException("correlationId must not be blank");
		}
		if (source == null) {
			throw new IllegalArgumentException("source must not be null");
		}
		evidence = evidence == null ? List.of() : List.copyOf(evidence);
	}

	/** Evidence portion of an incident intake command. */
	public record EvidenceCommand(
			EvidenceType type,
			String sourceSystem,
			String resourceReference,
			String description,
			Instant observedAt,
			String contentHash
	) {
		public EvidenceCommand {
			if (type == null) {
				throw new IllegalArgumentException("evidence type must not be null");
			}
			if (resourceReference == null || resourceReference.isBlank()) {
				throw new IllegalArgumentException("resourceReference must not be blank");
			}
		}
	}
}
