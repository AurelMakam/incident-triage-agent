package com.amltech.incidenttriage.incident.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

	@Test
	void evidenceOrderDoesNotChangeFingerprint() {
		Instant observedAt = Instant.parse("2026-12-31T10:00:00Z");
		var first = new IncidentIntakeCommand.EvidenceCommand(
				EvidenceType.METRICS, "monitor", "metric-1", null, observedAt, null);
		var second = new IncidentIntakeCommand.EvidenceCommand(
				EvidenceType.LOGS, "logger", "log-1", null, observedAt, null);
		assertEquals(IncidentIntakeCanonicalizer.fingerprint(withEvidence(List.of(first, second))),
				IncidentIntakeCanonicalizer.fingerprint(withEvidence(List.of(second, first))));
	}

	@Test
	void nullAndWhitespaceEvidenceDescriptionsHaveSameFingerprint() {
		assertEquals(IncidentIntakeCanonicalizer.fingerprint(command(null)),
				IncidentIntakeCanonicalizer.fingerprint(command("  ")));
	}

	@Test
	void currentlyLeadingWhitespaceCanChangeEvidenceOrderingAndFingerprint() {
		Instant observedAt = Instant.parse("2026-12-31T10:00:00Z");
		var first = new IncidentIntakeCommand.EvidenceCommand(
				EvidenceType.METRICS, "monitor", "metric-1", "a", observedAt, null);
		var padded = new IncidentIntakeCommand.EvidenceCommand(
				EvidenceType.METRICS, "monitor", "metric-1", " b", observedAt, null);
		var unpadded = new IncidentIntakeCommand.EvidenceCommand(
				EvidenceType.METRICS, "monitor", "metric-1", "b", observedAt, null);

		assertNotEquals(IncidentIntakeCanonicalizer.fingerprint(withEvidence(List.of(first, padded))),
				IncidentIntakeCanonicalizer.fingerprint(withEvidence(List.of(first, unpadded))));
	}

	private IncidentIntakeCommand withEvidence(List<IncidentIntakeCommand.EvidenceCommand> evidence) {
		IncidentIntakeCommand original = command("Synthetic metrics");
		return new IncidentIntakeCommand(original.idempotencyKey(), original.correlationId(),
				original.externalReference(), original.title(), original.description(), original.source(),
				original.applicationName(), original.affectedService(), original.environment(),
				original.detectedAt(), evidence);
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
