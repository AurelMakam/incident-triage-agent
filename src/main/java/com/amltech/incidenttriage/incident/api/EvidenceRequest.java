package com.amltech.incidenttriage.incident.api;

import com.amltech.incidenttriage.incident.domain.EvidenceType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;

/** Request DTO for one evidence reference. */
public record EvidenceRequest(
		@NotNull EvidenceType type,
		@Size(max = 255) String sourceSystem,
		@NotBlank String resourceReference,
		String description,
		Instant observedAt,
		@Size(max = 128) String contentHash
) {}
