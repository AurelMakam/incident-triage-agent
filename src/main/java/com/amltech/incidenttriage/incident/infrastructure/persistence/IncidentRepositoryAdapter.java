package com.amltech.incidenttriage.incident.infrastructure.persistence;

import com.amltech.incidenttriage.incident.application.IncidentRepository;
import com.amltech.incidenttriage.incident.domain.Incident;
import com.amltech.incidenttriage.incident.domain.IncidentStatus;
import com.amltech.incidenttriage.incident.domain.EvidenceReference;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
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

	private Incident map(IncidentEntity entity) {
		List<EvidenceReference> evidence = evidenceJpaRepository
				.findByIncident_IdOrderByObservedAtAsc(entity.getId())
				.stream()
				.map(EvidenceReferenceMapper::toDomain)
				.toList();
		return IncidentMapper.toDomain(entity, evidence);
	}
}
