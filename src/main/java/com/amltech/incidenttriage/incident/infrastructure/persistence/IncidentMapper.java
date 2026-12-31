package com.amltech.incidenttriage.incident.infrastructure.persistence;

import com.amltech.incidenttriage.incident.domain.Incident;
import java.util.List;

/** Maps between the incident domain aggregate and JPA incident entity. */
public final class IncidentMapper {

	private IncidentMapper() {
	}

	/** Maps a domain aggregate to a new or replaceable persistence entity. */
	public static IncidentEntity toEntity(Incident incident) {
		return new IncidentEntity(
				incident.id(), incident.externalReference(), incident.title(), incident.description(),
				incident.source(), incident.applicationName(), incident.affectedService(), incident.environment(),
				incident.category(), incident.severity(), incident.priority(), incident.categoryProvenance(),
				incident.severityProvenance(), incident.priorityProvenance(), incident.status(),
				incident.assignedTeam(), incident.correlationId(), incident.detectedAt(), incident.createdAt(),
				incident.updatedAt(), 0L
		);
	}

	/** Updates mutable persistence fields after lifecycle validation in the domain aggregate. */
	public static void updateEntity(IncidentEntity entity, Incident incident) {
		entity.setStatus(incident.status());
		entity.setUpdatedAt(incident.updatedAt());
	}

	/** Maps a JPA entity and separately loaded evidence to the domain aggregate. */
	public static Incident toDomain(IncidentEntity entity, List<com.amltech.incidenttriage.incident.domain.EvidenceReference> evidence) {
		return Incident.rehydrate(
				entity.getId(), entity.getExternalReference(), entity.getTitle(), entity.getDescription(),
				entity.getSource(), entity.getApplicationName(), entity.getAffectedService(), entity.getEnvironment(),
				entity.getCategory(), entity.getSeverity(), entity.getPriority(), entity.getCategoryProvenance(),
				entity.getSeverityProvenance(), entity.getPriorityProvenance(), entity.getStatus(),
				entity.getDetectedAt(), entity.getCreatedAt(), entity.getUpdatedAt(), entity.getAssignedTeam(),
				entity.getCorrelationId(), evidence
		);
	}
}
