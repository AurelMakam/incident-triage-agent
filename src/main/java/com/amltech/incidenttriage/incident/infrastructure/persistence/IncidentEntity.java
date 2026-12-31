package com.amltech.incidenttriage.incident.infrastructure.persistence;

import com.amltech.incidenttriage.incident.domain.ClassificationProvenance;
import com.amltech.incidenttriage.incident.domain.Environment;
import com.amltech.incidenttriage.incident.domain.IncidentCategory;
import com.amltech.incidenttriage.incident.domain.IncidentPriority;
import com.amltech.incidenttriage.incident.domain.IncidentSeverity;
import com.amltech.incidenttriage.incident.domain.IncidentSource;
import com.amltech.incidenttriage.incident.domain.IncidentStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

/** JPA persistence representation of an incident. */
@Entity
@Table(name = "incident")
public class IncidentEntity {

	@Id
	@Column(name = "id", nullable = false)
	private UUID id;

	@Column(name = "external_reference", length = 255)
	private String externalReference;

	@Column(name = "title", length = 500, nullable = false)
	private String title;

	@Column(name = "description", columnDefinition = "TEXT")
	private String description;

	@Enumerated(EnumType.STRING)
	@Column(name = "source", length = 30, nullable = false)
	private IncidentSource source;

	@Column(name = "application_name", length = 255)
	private String applicationName;

	@Column(name = "affected_service", length = 255)
	private String affectedService;

	@Enumerated(EnumType.STRING)
	@Column(name = "environment", length = 30, nullable = false)
	private Environment environment;

	@Enumerated(EnumType.STRING)
	@Column(name = "category", length = 40, nullable = false)
	private IncidentCategory category;

	@Enumerated(EnumType.STRING)
	@Column(name = "severity", length = 20, nullable = false)
	private IncidentSeverity severity;

	@Enumerated(EnumType.STRING)
	@Column(name = "priority", length = 20, nullable = false)
	private IncidentPriority priority;

	@Enumerated(EnumType.STRING)
	@Column(name = "category_provenance", length = 30, nullable = false)
	private ClassificationProvenance categoryProvenance;

	@Enumerated(EnumType.STRING)
	@Column(name = "severity_provenance", length = 30, nullable = false)
	private ClassificationProvenance severityProvenance;

	@Enumerated(EnumType.STRING)
	@Column(name = "priority_provenance", length = 30, nullable = false)
	private ClassificationProvenance priorityProvenance;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", length = 40, nullable = false)
	private IncidentStatus status;

	@Column(name = "assigned_team", length = 255)
	private String assignedTeam;

	@Column(name = "correlation_id", length = 255)
	private String correlationId;

	@Column(name = "detected_at")
	private Instant detectedAt;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Version
	@Column(name = "version", nullable = false)
	private long version;

	protected IncidentEntity() {
	}

	public IncidentEntity(
			UUID id,
			String externalReference,
			String title,
			String description,
			IncidentSource source,
			String applicationName,
			String affectedService,
			Environment environment,
			IncidentCategory category,
			IncidentSeverity severity,
			IncidentPriority priority,
			ClassificationProvenance categoryProvenance,
			ClassificationProvenance severityProvenance,
			ClassificationProvenance priorityProvenance,
			IncidentStatus status,
			String assignedTeam,
			String correlationId,
			Instant detectedAt,
			Instant createdAt,
			Instant updatedAt,
			long version
	) {
		this.id = id;
		this.externalReference = externalReference;
		this.title = title;
		this.description = description;
		this.source = source;
		this.applicationName = applicationName;
		this.affectedService = affectedService;
		this.environment = environment;
		this.category = category;
		this.severity = severity;
		this.priority = priority;
		this.categoryProvenance = categoryProvenance;
		this.severityProvenance = severityProvenance;
		this.priorityProvenance = priorityProvenance;
		this.status = status;
		this.assignedTeam = assignedTeam;
		this.correlationId = correlationId;
		this.detectedAt = detectedAt;
		this.createdAt = createdAt;
		this.updatedAt = updatedAt;
		this.version = version;
	}

	public UUID getId() { return id; }
	public String getExternalReference() { return externalReference; }
	public String getTitle() { return title; }
	public String getDescription() { return description; }
	public IncidentSource getSource() { return source; }
	public String getApplicationName() { return applicationName; }
	public String getAffectedService() { return affectedService; }
	public Environment getEnvironment() { return environment; }
	public IncidentCategory getCategory() { return category; }
	public IncidentSeverity getSeverity() { return severity; }
	public IncidentPriority getPriority() { return priority; }
	public ClassificationProvenance getCategoryProvenance() { return categoryProvenance; }
	public ClassificationProvenance getSeverityProvenance() { return severityProvenance; }
	public ClassificationProvenance getPriorityProvenance() { return priorityProvenance; }
	public IncidentStatus getStatus() { return status; }
	public String getAssignedTeam() { return assignedTeam; }
	public String getCorrelationId() { return correlationId; }
	public Instant getDetectedAt() { return detectedAt; }
	public Instant getCreatedAt() { return createdAt; }
	public Instant getUpdatedAt() { return updatedAt; }
	public long getVersion() { return version; }

	/** Updates the persisted lifecycle status for an aggregate after domain validation. */
	public void setStatus(IncidentStatus status) { this.status = status; }

	/** Updates the persisted modification time after domain validation. */
	public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }

	/** Updates the optimistic-lock version during mapper/repository operations. */
	public void setVersion(long version) { this.version = version; }
}
