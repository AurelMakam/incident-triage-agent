package com.amltech.incidenttriage.incident.api;

import com.amltech.incidenttriage.incident.domain.Environment;
import com.amltech.incidenttriage.incident.domain.IncidentSource;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Request DTO for incident intake. */
public class IncidentIntakeRequest {

	@Size(max = 255)
	private String externalReference;

	@NotBlank
	@Size(max = 500)
	private String title;

	private String description;

	@NotNull
	private IncidentSource source;

	@Size(max = 255)
	private String applicationName;

	@Size(max = 255)
	private String affectedService;

	private Environment environment;

	private Instant detectedAt;

	@Size(max = 100)
	@Valid
	private List<EvidenceRequest> evidence = new ArrayList<>();

	public String getExternalReference() { return externalReference; }
	public void setExternalReference(String externalReference) { this.externalReference = externalReference; }

	public String getTitle() { return title; }
	public void setTitle(String title) { this.title = title; }

	public String getDescription() { return description; }
	public void setDescription(String description) { this.description = description; }

	public IncidentSource getSource() { return source; }
	public void setSource(IncidentSource source) { this.source = source; }

	public String getApplicationName() { return applicationName; }
	public void setApplicationName(String applicationName) { this.applicationName = applicationName; }

	public String getAffectedService() { return affectedService; }
	public void setAffectedService(String affectedService) { this.affectedService = affectedService; }

	public Environment getEnvironment() { return environment; }
	public void setEnvironment(Environment environment) { this.environment = environment; }

	public Instant getDetectedAt() { return detectedAt; }
	public void setDetectedAt(Instant detectedAt) { this.detectedAt = detectedAt; }

	public List<EvidenceRequest> getEvidence() { return evidence; }
	public void setEvidence(List<EvidenceRequest> evidence) {
		this.evidence = evidence == null ? new ArrayList<>() : new ArrayList<>(evidence);
	}
}
