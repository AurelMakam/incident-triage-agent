package com.amltech.incidenttriage.incident.infrastructure.persistence;

import com.amltech.incidenttriage.incident.domain.IncidentStatus;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/** Spring Data repository for incident persistence entities. */
public interface IncidentJpaRepository extends JpaRepository<IncidentEntity, UUID>, JpaSpecificationExecutor<IncidentEntity> {

	/** Finds incidents by status with bounded pagination. */
	Page<IncidentEntity> findByStatus(IncidentStatus status, Pageable pageable);

}
