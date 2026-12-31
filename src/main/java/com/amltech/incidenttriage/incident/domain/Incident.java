package com.amltech.incidenttriage.incident.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Aggregate root for an operational incident and its evidence references.
 * Lifecycle state changes are permitted only through the named transition methods.
 */
public final class Incident {

	private final UUID id;
	private final String externalReference;
	private final String title;
	private final String description;
	private final IncidentSource source;
	private final String applicationName;
	private final String affectedService;
	private final Environment environment;
	private final IncidentCategory category;
	private final IncidentSeverity severity;
	private final IncidentPriority priority;
	private final ClassificationProvenance categoryProvenance;
	private final ClassificationProvenance severityProvenance;
	private final ClassificationProvenance priorityProvenance;
	private IncidentStatus status;
	private final Instant detectedAt;
	private final Instant createdAt;
	private Instant updatedAt;
	private final String assignedTeam;
	private final String correlationId;
	private final List<EvidenceReference> evidenceReferences;

	private Incident(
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
			Instant detectedAt,
			Instant createdAt,
			String assignedTeam,
			String correlationId
	) {
		this.id = require(id, "id");
		this.externalReference = normalizeOptional(externalReference, 255, "externalReference");
		this.title = requireText(title, 500, "title");
		this.description = description;
		this.source = require(source, "source");
		this.applicationName = normalizeOptional(applicationName, 255, "applicationName");
		this.affectedService = normalizeOptional(affectedService, 255, "affectedService");
		this.environment = environment == null ? Environment.UNKNOWN : environment;
		this.category = category == null ? IncidentCategory.UNKNOWN : category;
		this.severity = severity == null ? IncidentSeverity.UNKNOWN : severity;
		this.priority = priority == null ? IncidentPriority.UNKNOWN : priority;
		this.categoryProvenance = categoryProvenance == null ? ClassificationProvenance.UNSPECIFIED : categoryProvenance;
		this.severityProvenance = severityProvenance == null ? ClassificationProvenance.UNSPECIFIED : severityProvenance;
		this.priorityProvenance = priorityProvenance == null ? ClassificationProvenance.UNSPECIFIED : priorityProvenance;
		this.status = IncidentStatus.OPEN;
		this.detectedAt = detectedAt;
		this.createdAt = require(createdAt, "createdAt");
		this.updatedAt = this.createdAt;
		this.assignedTeam = normalizeOptional(assignedTeam, 255, "assignedTeam");
		this.correlationId = normalizeOptional(correlationId, 255, "correlationId");
		this.evidenceReferences = new ArrayList<>();
	}

	/**
	 * Creates a new incident in the OPEN lifecycle state.
	 *
	 * @param id stable incident identifier
	 * @param externalReference optional source-system reference
	 * @param title required incident title
	 * @param description optional incident description
	 * @param source required incident source
	 * @param applicationName optional application name
	 * @param affectedService optional affected service
	 * @param environment optional environment; UNKNOWN is used when omitted
	 * @param category optional source/human category; UNKNOWN is used when omitted
	 * @param severity optional source/human severity; UNKNOWN is used when omitted
	 * @param priority optional source/human priority; UNKNOWN is used when omitted
	 * @param categoryProvenance provenance of category
	 * @param severityProvenance provenance of severity
	 * @param priorityProvenance provenance of priority
	 * @param detectedAt optional detection time
	 * @param createdAt required creation time
	 * @param assignedTeam optional assigned team
	 * @param correlationId optional correlation identifier
	 * @return a new OPEN incident
	 */
	public static Incident create(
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
			Instant detectedAt,
			Instant createdAt,
			String assignedTeam,
			String correlationId
	) {
		return new Incident(id, externalReference, title, description, source, applicationName,
				affectedService, environment, category, severity, priority, categoryProvenance,
				severityProvenance, priorityProvenance, detectedAt, createdAt, assignedTeam, correlationId);
	}

	public void beginTriaging(Instant at) {
		transition(IncidentStatus.TRIAGING, at);
	}

	public void cancel(Instant at) {
		transition(IncidentStatus.CANCELLED, at);
	}

	public void beginInvestigation(Instant at) {
		transition(IncidentStatus.UNDER_INVESTIGATION, at);
	}

	public void returnToOpen(Instant at) {
		transition(IncidentStatus.OPEN, at);
	}

	public void beginMitigation(Instant at) {
		transition(IncidentStatus.MITIGATING, at);
	}

	public void pauseInvestigation(Instant at) {
		transition(IncidentStatus.OPEN, at);
	}

	public void startMonitoring(Instant at) {
		transition(IncidentStatus.MONITORING, at);
	}

	public void returnToInvestigation(Instant at) {
		transition(IncidentStatus.UNDER_INVESTIGATION, at);
	}

	public void resolve(Instant at) {
		transition(IncidentStatus.RESOLVED, at);
	}

	public void close(Instant at) {
		transition(IncidentStatus.CLOSED, at);
	}

	public void addEvidenceReference(EvidenceReference evidence, Instant at) {
		require(evidence, "evidence");
		if (!id.equals(evidence.incidentId())) {
			throw new IllegalArgumentException("Evidence reference belongs to a different incident");
		}
		Instant validAt = requireMonotonicTimestamp(at);
		if (evidenceReferences.stream().anyMatch(existing -> existing.id().equals(evidence.id()))) {
			throw new IllegalArgumentException("Evidence reference already belongs to this incident");
		}
		evidenceReferences.add(evidence);
		updatedAt = validAt;
	}

	void transitionTo(IncidentStatus target, Instant at) {
		transition(target, at);
	}

	private void transition(IncidentStatus target, Instant at) {
		Instant validAt = requireMonotonicTimestamp(at);
		boolean allowed = switch (status) {
			case OPEN -> target == IncidentStatus.TRIAGING || target == IncidentStatus.CANCELLED;
			case TRIAGING -> target == IncidentStatus.UNDER_INVESTIGATION || target == IncidentStatus.OPEN;
			case UNDER_INVESTIGATION -> target == IncidentStatus.MITIGATING || target == IncidentStatus.OPEN;
			case MITIGATING -> target == IncidentStatus.MONITORING || target == IncidentStatus.UNDER_INVESTIGATION;
			case MONITORING -> target == IncidentStatus.RESOLVED || target == IncidentStatus.UNDER_INVESTIGATION;
			case RESOLVED -> target == IncidentStatus.CLOSED || target == IncidentStatus.UNDER_INVESTIGATION;
			case CLOSED, CANCELLED -> false;
		};
		if (!allowed) {
			throw new IllegalStateException("Invalid incident transition: " + status + " -> " + target);
		}
		status = target;
		updatedAt = validAt;
	}

	/**
	 * Restores an aggregate from persistence without exposing an arbitrary status setter.
	 *
	 * @param id stable incident identifier
	 * @param externalReference optional source-system reference
	 * @param title required incident title
	 * @param description optional incident description
	 * @param source required incident source
	 * @param applicationName optional application name
	 * @param affectedService optional affected service
	 * @param environment optional environment
	 * @param category optional category
	 * @param severity optional severity
	 * @param priority optional priority
	 * @param categoryProvenance category provenance
	 * @param severityProvenance severity provenance
	 * @param priorityProvenance priority provenance
	 * @param status persisted lifecycle status
	 * @param detectedAt optional detection time
	 * @param createdAt persisted creation time
	 * @param updatedAt persisted update time
	 * @param assignedTeam optional assigned team
	 * @param correlationId optional correlation identifier
	 * @param evidence persisted evidence references
	 * @return a rehydrated incident aggregate
	 */
	public static Incident rehydrate(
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
			Instant detectedAt,
			Instant createdAt,
			Instant updatedAt,
			String assignedTeam,
			String correlationId,
			List<EvidenceReference> evidence
	) {
		Incident incident = create(id, externalReference, title, description, source,
				applicationName, affectedService, environment, category, severity, priority,
				categoryProvenance, severityProvenance, priorityProvenance, detectedAt,
				createdAt, assignedTeam, correlationId);
		Objects.requireNonNull(status, "status must not be null");
		Objects.requireNonNull(updatedAt, "updatedAt must not be null");
		if (updatedAt.isBefore(createdAt)) {
			throw new IllegalArgumentException("updatedAt must not be before createdAt");
		}
		incident.status = status;
		incident.updatedAt = updatedAt;
		if (evidence != null) {
			for (EvidenceReference reference : evidence) {
				if (!id.equals(reference.incidentId())) {
					throw new IllegalArgumentException("Evidence reference belongs to a different incident");
				}
				incident.evidenceReferences.add(reference);
			}
		}
		return incident;
	}

	private Instant requireMonotonicTimestamp(Instant at) {
		Instant validAt = require(at, "timestamp");
		if (validAt.isBefore(updatedAt)) {
			throw new IllegalArgumentException("Timestamp must not be before updatedAt");
		}
		return validAt;
	}

	public UUID id() {
		return id;
	}

	public String externalReference() {
		return externalReference;
	}

	public String title() {
		return title;
	}

	public String description() {
		return description;
	}

	public IncidentSource source() {
		return source;
	}

	public String applicationName() {
		return applicationName;
	}

	public String affectedService() {
		return affectedService;
	}

	public Environment environment() {
		return environment;
	}

	public IncidentCategory category() {
		return category;
	}

	public IncidentSeverity severity() {
		return severity;
	}

	public IncidentPriority priority() {
		return priority;
	}

	public ClassificationProvenance categoryProvenance() {
		return categoryProvenance;
	}

	public ClassificationProvenance severityProvenance() {
		return severityProvenance;
	}

	public ClassificationProvenance priorityProvenance() {
		return priorityProvenance;
	}

	public IncidentStatus status() {
		return status;
	}

	public Instant detectedAt() {
		return detectedAt;
	}

	public Instant createdAt() {
		return createdAt;
	}

	public Instant updatedAt() {
		return updatedAt;
	}

	public String assignedTeam() {
		return assignedTeam;
	}

	public String correlationId() {
		return correlationId;
	}

	public List<EvidenceReference> evidenceReferences() {
		return Collections.unmodifiableList(evidenceReferences);
	}

	private static <T> T require(T value, String fieldName) {
		return Objects.requireNonNull(value, fieldName + " must not be null");
	}

	private static String requireText(String value, int maxLength, String fieldName) {
		if (value == null || value.isBlank()) {
			throw new IllegalArgumentException(fieldName + " must not be blank");
		}
		if (value.length() > maxLength) {
			throw new IllegalArgumentException(fieldName + " must not exceed " + maxLength + " characters");
		}
		return value;
	}

	private static String normalizeOptional(String value, int maxLength, String fieldName) {
		if (value == null) {
			return null;
		}
		if (value.length() > maxLength) {
			throw new IllegalArgumentException(fieldName + " must not exceed " + maxLength + " characters");
		}
		return value;
	}
}
