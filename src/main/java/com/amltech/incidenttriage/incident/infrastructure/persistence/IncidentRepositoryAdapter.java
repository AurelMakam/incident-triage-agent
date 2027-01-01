package com.amltech.incidenttriage.incident.infrastructure.persistence;

import com.amltech.incidenttriage.incident.application.IncidentRepository;
import com.amltech.incidenttriage.incident.domain.Incident;
import com.amltech.incidenttriage.incident.domain.Environment;
import com.amltech.incidenttriage.incident.domain.IncidentSource;
import com.amltech.incidenttriage.incident.domain.IncidentStatus;
import java.time.Instant;
import com.amltech.incidenttriage.incident.domain.EvidenceReference;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** JPA adapter implementing the incident persistence port. */
@Repository
public class IncidentRepositoryAdapter implements IncidentRepository {

	private final IncidentJpaRepository incidentJpaRepository;
	private final EvidenceReferenceJpaRepository evidenceJpaRepository;

	/** Creates an adapter for the incident and evidence JPA repositories. */
	public IncidentRepositoryAdapter(
			IncidentJpaRepository incidentJpaRepository,
			EvidenceReferenceJpaRepository evidenceJpaRepository
	) {
		this.incidentJpaRepository = incidentJpaRepository;
		this.evidenceJpaRepository = evidenceJpaRepository;
	}

	/** {@inheritDoc} */
	@Override
	@Transactional
	public Incident save(Incident incident) {
		IncidentEntity entity = incidentJpaRepository.findById(incident.id())
				.map(existing -> {
					IncidentMapper.updateEntity(existing, incident);
					return existing;
				})
				.orElseGet(() -> IncidentMapper.toEntity(incident));
		IncidentEntity savedEntity = incidentJpaRepository.save(entity);

		for (EvidenceReference evidence : incident.evidenceReferences()) {
			if (!evidenceJpaRepository.existsById(evidence.id())) {
				EvidenceReferenceEntity evidenceEntity = EvidenceReferenceMapper.toEntity(evidence, savedEntity);
				evidenceJpaRepository.save(evidenceEntity);
			}
		}

		return map(savedEntity);
	}

	/** {@inheritDoc} */
	@Override
	@Transactional(readOnly = true)
	public Optional<Incident> findById(UUID incidentId) {
		return incidentJpaRepository.findById(incidentId).map(this::map);
	}

	/** {@inheritDoc} */
	@Override
	@Transactional(readOnly = true)
	public Page<Incident> findByStatus(IncidentStatus status, Pageable pageable) {
		return incidentJpaRepository.findByStatus(status, pageable).map(this::map);
	}

	/** {@inheritDoc} */
	@Override
	@Transactional(readOnly = true)
	public Page<Incident> findAll(Pageable pageable) {
		return incidentJpaRepository.findAll(pageable).map(this::map);
	}

	@Override
	@Transactional(readOnly = true)
	public Page<Incident> search(IncidentStatus status, IncidentSource source,
			Environment environment, Instant detectedAtFrom, Instant detectedAtTo, Pageable pageable) {
		Specification<IncidentEntity> specification = (root, query, criteriaBuilder) -> {
			var predicates = new java.util.ArrayList<jakarta.persistence.criteria.Predicate>();
			if (status != null) {
				predicates.add(criteriaBuilder.equal(root.get("status"), status));
			}
			if (source != null) {
				predicates.add(criteriaBuilder.equal(root.get("source"), source));
			}
			if (environment != null) {
				predicates.add(criteriaBuilder.equal(root.get("environment"), environment));
			}
			if (detectedAtFrom != null) {
				predicates.add(criteriaBuilder.greaterThanOrEqualTo(root.get("detectedAt"), detectedAtFrom));
			}
			if (detectedAtTo != null) {
				predicates.add(criteriaBuilder.lessThanOrEqualTo(root.get("detectedAt"), detectedAtTo));
			}
			return criteriaBuilder.and(predicates.toArray(jakarta.persistence.criteria.Predicate[]::new));
		};
		Page<IncidentEntity> entities = incidentJpaRepository.findAll(specification, pageable);
		if (entities.isEmpty()) {
			return entities.map(this::map);
		}
		List<UUID> incidentIds = entities.getContent().stream().map(IncidentEntity::getId).toList();
		java.util.Map<UUID, List<EvidenceReference>> evidenceByIncident =
				new java.util.HashMap<>();
		for (EvidenceReferenceEntity evidence : evidenceJpaRepository.findByIncident_IdInOrderByObservedAtAscIdAsc(incidentIds)) {
			EvidenceReference domainEvidence = EvidenceReferenceMapper.toDomain(evidence);
			evidenceByIncident
					.computeIfAbsent(domainEvidence.incidentId(), ignored -> new java.util.ArrayList<>())
					.add(domainEvidence);
		}
		return entities.map(entity -> IncidentMapper.toDomain(
				entity, evidenceByIncident.getOrDefault(entity.getId(), List.of())));
	}

	private Incident map(IncidentEntity entity) {
		List<EvidenceReference> evidence = evidenceJpaRepository
				.findByIncident_IdOrderByObservedAtAscIdAsc(entity.getId())
				.stream()
				.map(EvidenceReferenceMapper::toDomain)
				.toList();
		return IncidentMapper.toDomain(entity, evidence);
	}
}
