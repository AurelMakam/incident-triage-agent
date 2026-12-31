package com.amltech.incidenttriage.incident.infrastructure.persistence;

import com.amltech.incidenttriage.incident.domain.EvidenceType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** JPA persistence representation of an evidence reference. */
@Entity
@Table(name = "evidence_reference")
public class EvidenceReferenceEntity {

	@Id
	@Column(name = "id", nullable = false)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "incident_id", nullable = false)
	private IncidentEntity incident;

	@Enumerated(EnumType.STRING)
	@Column(name = "evidence_type", length = 30, nullable = false)
	private EvidenceType type;

	@Column(name = "source_system", length = 255)
	private String sourceSystem;

	@Column(name = "resource_reference", nullable = false, columnDefinition = "TEXT")
	private String resourceReference;

	@Column(name = "description", columnDefinition = "TEXT")
	private String description;

	@Column(name = "observed_at")
	private Instant observedAt;

	@Column(name = "content_hash", length = 128)
	private String contentHash;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	protected EvidenceReferenceEntity() {
	}

	public EvidenceReferenceEntity(
			UUID id,
			IncidentEntity incident,
			EvidenceType type,
			String sourceSystem,
			String resourceReference,
			String description,
			Instant observedAt,
			String contentHash,
			Instant createdAt
	) {
		this.id = id;
		this.incident = incident;
		this.type = type;
		this.sourceSystem = sourceSystem;
		this.resourceReference = resourceReference;
		this.description = description;
		this.observedAt = observedAt;
		this.contentHash = contentHash;
		this.createdAt = createdAt;
	}

	public UUID getId() { return id; }
	public IncidentEntity getIncident() { return incident; }
	public EvidenceType getType() { return type; }
	public String getSourceSystem() { return sourceSystem; }
	public String getResourceReference() { return resourceReference; }
	public String getDescription() { return description; }
	public Instant getObservedAt() { return observedAt; }
	public String getContentHash() { return contentHash; }
	public Instant getCreatedAt() { return createdAt; }
}
