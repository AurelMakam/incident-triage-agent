package com.amltech.incidenttriage.incident.infrastructure.persistence;

import com.amltech.incidenttriage.incident.domain.EvidenceReference;

/** Maps between evidence-reference domain objects and JPA entities. */
public final class EvidenceReferenceMapper {

	private EvidenceReferenceMapper() {
	}

	/** Maps a domain evidence reference to a JPA entity linked to the incident entity. */
	public static EvidenceReferenceEntity toEntity(EvidenceReference evidence, IncidentEntity incident) {
		return new EvidenceReferenceEntity(
				evidence.id(), incident, evidence.type(), evidence.sourceSystem(), evidence.resourceReference(),
				evidence.description(), evidence.observedAt(), evidence.contentHash(), evidence.createdAt()
		);
	}

	/** Maps a JPA evidence entity to the pure domain representation. */
	public static EvidenceReference toDomain(EvidenceReferenceEntity entity) {
		return EvidenceReference.create(
				entity.getId(), entity.getIncident().getId(), entity.getType(), entity.getSourceSystem(),
				entity.getResourceReference(), entity.getDescription(), entity.getObservedAt(),
				entity.getContentHash(), entity.getCreatedAt()
		);
	}
}
