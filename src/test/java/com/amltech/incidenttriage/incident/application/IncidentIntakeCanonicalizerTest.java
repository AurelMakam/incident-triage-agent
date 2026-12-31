package com.amltech.incidenttriage.incident.application;

import static org.junit.jupiter.api.Assertions.assertNotEquals;

import com.amltech.incidenttriage.incident.domain.Environment;
import com.amltech.incidenttriage.incident.domain.EvidenceType;
import com.amltech.incidenttriage.incident.domain.IncidentSource;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class IncidentIntakeCanonicalizerTest {

	@Test
	void evidenceDescriptionDifferenceChangesFingerprint() {
		IncidentIntakeCommand first = command("Synthetic metrics A");
		IncidentIntakeCommand second = command("Synthetic metrics B");

		assertNotEquals(
				IncidentIntakeCanonicalizer.fingerprint(first),
				IncidentIntakeCanonicalizer.fingerprint(second)
		);
	}

	private IncidentIntakeCommand command(String evidenceDescription) {
		Instant detectedAt = Instant.parse("2026-12-31T10:00:00Z");
		return new IncidentIntakeCommand(
				"canonical-evidence-1",
				"corr-canonical-1",
				"SIM-CANONICAL-1",
				"Synthetic incident",
				"Synthetic description",
				IncidentSource.SIMULATOR,
				"payments-api",
				"payment-processing",
				Environment.QA,
				detectedAt,
				List.of(new IncidentIntakeCommand.EvidenceCommand(
						EvidenceType.METRICS,
						"synthetic-monitor",
						"metric-set-1",
						evidenceDescription,
						detectedAt,
						"abc123"
				))
		);
	}
}
