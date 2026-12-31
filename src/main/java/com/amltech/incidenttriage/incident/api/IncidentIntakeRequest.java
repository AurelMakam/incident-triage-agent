package com.amltech.incidenttriage.incident.api;

import com.amltech.incidenttriage.incident.domain.Environment;
import com.amltech.incidenttriage.incident.domain.IncidentSource;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

/** Request DTO for incident intake. */
public record IncidentIntakeRequest(
		@Size(max = 255) String externalReference,
		@NotBlank @Size(max = 500) String title,
		String description,
		@NotNull IncidentSource source,
		@Size(max = 255) String applicationName,
		@Size(max = 255) String affectedService,
		Environment environment,
		Instant detectedAt,
		@Size(max = 100) List<@jakarta.validation.Valid EvidenceRequest> evidence
) {
	public IncidentIntakeRequest {
		evidence = evidence == null ? List.of() : List.copyOf(evidence);
	}
}
