package com.amltech.incidenttriage.incident.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class IncidentTest {

	private static final Instant CREATED_AT = Instant.parse("2026-12-30T10:00:00Z");

	@Test
	void startsOpenAndUsesUnknownDefaults() {
		Incident incident = createIncident();

		assertEquals(IncidentStatus.OPEN, incident.status());
		assertEquals(Environment.UNKNOWN, incident.environment());
		assertEquals(IncidentCategory.UNKNOWN, incident.category());
		assertEquals(IncidentSeverity.UNKNOWN, incident.severity());
		assertEquals(IncidentPriority.UNKNOWN, incident.priority());
		assertEquals(ClassificationProvenance.UNSPECIFIED, incident.categoryProvenance());
		assertEquals(ClassificationProvenance.UNSPECIFIED, incident.severityProvenance());
		assertEquals(ClassificationProvenance.UNSPECIFIED, incident.priorityProvenance());
		assertEquals(CREATED_AT, incident.createdAt());
		assertEquals(CREATED_AT, incident.updatedAt());
	}

	@Test
	void rejectsMissingId() {
		assertThrows(NullPointerException.class, () -> Incident.create(
				null, null, "Synthetic title", null, IncidentSource.SIMULATOR, null, null,
				null, null, null, null, null, null, null, null, CREATED_AT, null, null));
	}

	@Test
	void rejectsMissingSource() {
		assertThrows(NullPointerException.class, () -> Incident.create(
				UUID.randomUUID(), null, "Synthetic title", null, null, null, null,
				null, null, null, null, null, null, null, null, CREATED_AT, null, null));
	}

	@Test
	void rejectsBlankOrOverlongTitle() {
		assertThrows(IllegalArgumentException.class, () -> createIncidentWithTitle("  "));
		assertThrows(IllegalArgumentException.class, () -> createIncidentWithTitle("t".repeat(501)));
	}

	@Test
	void rejectsOverlongOptionalLength() {
		assertThrows(IllegalArgumentException.class, () -> Incident.create(
				UUID.randomUUID(), "e".repeat(256), "Synthetic title", null, IncidentSource.SIMULATOR,
				null, null, null, null, null, null, null, null, null, null, CREATED_AT, null, null));
	}

	@Test
	void rejectsTimestampBeforeCreationOrUpdate() {
		Incident incident = createIncident();
		assertThrows(IllegalArgumentException.class,
				() -> incident.beginTriaging(CREATED_AT.minusSeconds(1)));
	}

	@Test
	void evidenceMustBelongToIncidentAndUpdateTimestamp() {
		Incident incident = createIncident();
		Instant evidenceAt = CREATED_AT.plusSeconds(30);
		EvidenceReference evidence = EvidenceReference.create(
				UUID.randomUUID(), incident.id(), EvidenceType.METRICS, null,
				"synthetic-resource", null, evidenceAt, null, evidenceAt);

		incident.addEvidenceReference(evidence, evidenceAt);

		assertEquals(1, incident.evidenceReferences().size());
		assertEquals(evidenceAt, incident.updatedAt());
		assertThrows(IllegalArgumentException.class, () -> incident.addEvidenceReference(
				EvidenceReference.create(UUID.randomUUID(), UUID.randomUUID(), EvidenceType.LOGS,
						null, "other-resource", null, evidenceAt, null, evidenceAt),
				evidenceAt));
	}

	@Test
	void rejectsDuplicateEvidenceId() {
		Incident incident = createIncident();
		UUID evidenceId = UUID.randomUUID();
		Instant evidenceAt = CREATED_AT.plusSeconds(30);
		EvidenceReference evidence = EvidenceReference.create(
				evidenceId, incident.id(), EvidenceType.LOGS, null,
				"synthetic-resource", null, evidenceAt, null, evidenceAt);

		incident.addEvidenceReference(evidence, evidenceAt);

		assertThrows(IllegalArgumentException.class, () -> incident.addEvidenceReference(evidence, evidenceAt.plusSeconds(1)));
	}

	private static Incident createIncident() {
		return createIncidentWithTitle("Synthetic latency incident");
	}

	private static Incident createIncidentWithTitle(String title) {
		return Incident.create(
				UUID.randomUUID(), null, title, null, IncidentSource.SIMULATOR, null, null,
				null, null, null, null, null, null, null, null, CREATED_AT, null, null);
	}
}
