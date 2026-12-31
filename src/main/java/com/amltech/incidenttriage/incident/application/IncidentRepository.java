package com.amltech.incidenttriage.incident.application;

import com.amltech.incidenttriage.incident.domain.Incident;
import com.amltech.incidenttriage.incident.domain.IncidentStatus;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** Persistence port for incident aggregate operations. */
public interface IncidentRepository {

	/** Saves an incident and its evidence atomically. */
	Incident save(Incident incident);

	/** Finds an incident and loads its evidence. */
	Optional<Incident> findById(UUID incidentId);

	/** Lists incidents by status with bounded pagination. */
	Page<Incident> findByStatus(IncidentStatus status, Pageable pageable);

	/** Lists incidents with bounded pagination. */
	Page<Incident> findAll(Pageable pageable);
}
