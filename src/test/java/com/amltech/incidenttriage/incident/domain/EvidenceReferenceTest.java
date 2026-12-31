package com.amltech.incidenttriage.incident.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class EvidenceReferenceTest {

	private static final Instant NOW = Instant.parse("2026-12-30T10:00:00Z");

	@Test
	void createsEvidenceReferenceWithOpaqueResourceIdentifier() {
		UUID incidentId = UUID.randomUUID();
		UUID evidenceId = UUID.randomUUID();

		EvidenceReference evidence = EvidenceReference.create(
				evidenceId,
				incidentId,
				EvidenceType.METRICS,
				"synthetic-monitor",
				"metric-set-123",
				"Synthetic latency snapshot",
				NOW,
				"abc123",
				NOW
		);

		assertEquals(evidenceId, evidence.id());
		assertEquals(incidentId, evidence.incidentId());
		assertEquals("metric-set-123", evidence.resourceReference());
	}

	@Test
	void rejectsBlankResourceReference() {
		assertThrows(IllegalArgumentException.class, () -> EvidenceReference.create(
				UUID.randomUUID(), UUID.randomUUID(), EvidenceType.LOGS, null, "  ", null, null, null, NOW));
	}

	@Test
	void rejectsOverlongSourceSystem() {
		assertThrows(IllegalArgumentException.class, () -> EvidenceReference.create(
				UUID.randomUUID(), UUID.randomUUID(), EvidenceType.LOGS,
				"x".repeat(256), "synthetic-resource", null, null, null, NOW));
	}

	@Test
	void rejectsOverlongContentHash() {
		assertThrows(IllegalArgumentException.class, () -> EvidenceReference.create(
				UUID.randomUUID(), UUID.randomUUID(), EvidenceType.LOGS,
				null, "synthetic-resource", null, null, "h".repeat(129), NOW));
	}
}
