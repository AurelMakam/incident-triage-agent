package com.amltech.incidenttriage.incident.api;

import com.amltech.incidenttriage.incident.domain.EvidenceType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;

/** Request DTO for one evidence reference. */
public class EvidenceRequest {

	@NotNull
	private EvidenceType type;

	@Size(max = 255)
	private String sourceSystem;

	@NotBlank
	private String resourceReference;

	private String description;

	private Instant observedAt;

	@Size(max = 128)
	private String contentHash;

	public EvidenceType getType() { return type; }
	public void setType(EvidenceType type) { this.type = type; }

	public String getSourceSystem() { return sourceSystem; }
	public void setSourceSystem(String sourceSystem) { this.sourceSystem = sourceSystem; }

	public String getResourceReference() { return resourceReference; }
	public void setResourceReference(String resourceReference) { this.resourceReference = resourceReference; }

	public String getDescription() { return description; }
	public void setDescription(String description) { this.description = description; }

	public Instant getObservedAt() { return observedAt; }
	public void setObservedAt(Instant observedAt) { this.observedAt = observedAt; }

	public String getContentHash() { return contentHash; }
	public void setContentHash(String contentHash) { this.contentHash = contentHash; }
}
