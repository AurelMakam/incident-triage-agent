package com.amltech.incidenttriage.incident.api;

import com.amltech.incidenttriage.incident.application.IncidentIntakeCommand;
import com.amltech.incidenttriage.incident.domain.Incident;
import java.util.List;

/** Explicit API/domain mapping for incident endpoints. */
public final class IncidentApiMapper {

	private IncidentApiMapper() {
	}

	/** Maps an intake request to an application command. */
	public static IncidentIntakeCommand toCommand(
			IncidentIntakeRequest request,
			String idempotencyKey,
			String correlationId
	) {
		List<IncidentIntakeCommand.EvidenceCommand> evidence = request.evidence().stream()
				.map(item -> new IncidentIntakeCommand.EvidenceCommand(
						item.type(), item.sourceSystem(), item.resourceReference(), item.description(),
						item.observedAt(), item.contentHash()))
				.toList();

		return new IncidentIntakeCommand(
				idempotencyKey,
				correlationId,
				request.externalReference(),
				request.title(),
				request.description(),
				request.source(),
				request.applicationName(),
				request.affectedService(),
				request.environment(),
				request.detectedAt(),
				evidence
		);
	}

	/** Maps a domain incident and its evidence to a REST response. */
	public static IncidentResponse toResponse(Incident incident) {
		List<IncidentEvidenceResponse> evidence = incident.evidenceReferences().stream()
				.map(item -> new IncidentEvidenceResponse(
						item.id(), item.type(), item.sourceSystem(), item.resourceReference(),
						item.description(), item.observedAt(), item.contentHash()))
				.toList();

		return new IncidentResponse(
				incident.id(), incident.externalReference(), incident.title(), incident.description(),
				incident.source(), incident.applicationName(), incident.affectedService(), incident.environment(),
				incident.category(), incident.severity(), incident.priority(), incident.status(),
				incident.detectedAt(), incident.createdAt(), incident.updatedAt(), incident.assignedTeam(),
				incident.correlationId(), evidence
		);
	}
}
