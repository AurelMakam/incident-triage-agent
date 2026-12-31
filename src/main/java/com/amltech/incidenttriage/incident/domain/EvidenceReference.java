package com.amltech.incidenttriage.incident.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public final class EvidenceReference {

	private final UUID id;
	private final UUID incidentId;
	private final EvidenceType type;
	private final String sourceSystem;
	private final String resourceReference;
	private final String description;
	private final Instant observedAt;
	private final String contentHash;
	private final Instant createdAt;

	private EvidenceReference(
			UUID id,
			UUID incidentId,
			EvidenceType type,
			String sourceSystem,
			String resourceReference,
			String description,
			Instant observedAt,
			String contentHash,
			Instant createdAt
	) {
		this.id = require(id, "id");
		this.incidentId = require(incidentId, "incidentId");
		this.type = require(type, "type");
		this.sourceSystem = normalizeOptional(sourceSystem, 255, "sourceSystem");
		this.resourceReference = requireText(resourceReference, "resourceReference");
		this.description = description;
		this.observedAt = observedAt;
		this.contentHash = normalizeOptional(contentHash, 128, "contentHash");
		this.createdAt = require(createdAt, "createdAt");
	}

	public static EvidenceReference create(
			UUID id,
			UUID incidentId,
			EvidenceType type,
			String sourceSystem,
			String resourceReference,
			String description,
			Instant observedAt,
			String contentHash,
			Instant createdAt
	) {
		return new EvidenceReference(id, incidentId, type, sourceSystem, resourceReference,
				description, observedAt, contentHash, createdAt);
	}

	public UUID id() {
		return id;
	}

	public UUID incidentId() {
		return incidentId;
	}

	public EvidenceType type() {
		return type;
	}

	public String sourceSystem() {
		return sourceSystem;
	}

	public String resourceReference() {
		return resourceReference;
	}

	public String description() {
		return description;
	}

	public Instant observedAt() {
		return observedAt;
	}

	public String contentHash() {
		return contentHash;
	}

	public Instant createdAt() {
		return createdAt;
	}

	private static <T> T require(T value, String fieldName) {
		return Objects.requireNonNull(value, fieldName + " must not be null");
	}

	private static String requireText(String value, String fieldName) {
		if (value == null || value.isBlank()) {
			throw new IllegalArgumentException(fieldName + " must not be blank");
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
