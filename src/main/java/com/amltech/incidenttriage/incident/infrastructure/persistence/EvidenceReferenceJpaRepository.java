package com.amltech.incidenttriage.incident.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data repository for evidence-reference persistence entities. */
public interface EvidenceReferenceJpaRepository extends JpaRepository<EvidenceReferenceEntity, UUID> {

	/** Finds evidence for an incident ordered by observed time when available. */
	List<EvidenceReferenceEntity> findByIncident_IdOrderByObservedAtAsc(UUID incidentId);

	/** Finds evidence for a bounded set of incident IDs. */
	List<EvidenceReferenceEntity> findByIncident_IdIn(List<UUID> incidentIds);
}
