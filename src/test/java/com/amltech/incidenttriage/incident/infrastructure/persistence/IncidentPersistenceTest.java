package com.amltech.incidenttriage.incident.infrastructure.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.amltech.incidenttriage.incident.application.IncidentRepository;
import com.amltech.incidenttriage.incident.domain.ClassificationProvenance;
import com.amltech.incidenttriage.incident.domain.Environment;
import com.amltech.incidenttriage.incident.domain.EvidenceReference;
import com.amltech.incidenttriage.incident.domain.EvidenceType;
import com.amltech.incidenttriage.incident.domain.Incident;
import com.amltech.incidenttriage.incident.domain.IncidentCategory;
import com.amltech.incidenttriage.incident.domain.IncidentPriority;
import com.amltech.incidenttriage.incident.domain.IncidentSeverity;
import com.amltech.incidenttriage.incident.domain.IncidentSource;
import com.amltech.incidenttriage.incident.domain.IncidentStatus;
import java.time.Instant;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class IncidentPersistenceTest {

	@Container
	static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.7")
			.withDatabaseName("incident_triage")
			.withUsername("test")
			.withPassword("test");

	@DynamicPropertySource
	static void configureDatabase(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", postgres::getJdbcUrl);
		registry.add("spring.datasource.username", postgres::getUsername);
		registry.add("spring.datasource.password", postgres::getPassword);
	}

	@Autowired
	private Flyway flyway;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private IncidentRepository incidentRepository;

	@Autowired
	private IncidentJpaRepository incidentJpaRepository;

	@Test
	void appliesInitialMigrationOnFreshDatabase() {
		flyway.migrate();

		Integer incidentCount = jdbcTemplate.queryForObject(
				"select count(*) from information_schema.tables where table_schema = 'public' and table_name = 'incident'",
				Integer.class);
		Integer evidenceCount = jdbcTemplate.queryForObject(
				"select count(*) from information_schema.tables where table_schema = 'public' and table_name = 'evidence_reference'",
				Integer.class);

		assertEquals(1, incidentCount);
		assertEquals(1, evidenceCount);
		assertTrue(flyway.info().current().getVersion().toString().equals("2"));
	}

	@Test
	void roundTripsIncidentAndEvidenceWithEnumsAndProvenance() {
		Instant createdAt = Instant.parse("2026-12-30T10:00:00Z");
		Instant evidenceAt = createdAt.plusSeconds(30);
		Incident incident = Incident.create(
				UUID.randomUUID(), "SIM-2026-0001", "Synthetic payment latency", "Synthetic description",
				IncidentSource.SIMULATOR, "payments-api", "payment-processing", Environment.QA,
				IncidentCategory.APPLICATION, IncidentSeverity.SEV2, IncidentPriority.P2,
				ClassificationProvenance.HUMAN, ClassificationProvenance.HUMAN,
				ClassificationProvenance.SOURCE_SYSTEM, evidenceAt, createdAt,
				"synthetic-team", "synthetic-correlation");
		incident.addEvidenceReference(EvidenceReference.create(
				UUID.randomUUID(), incident.id(), EvidenceType.METRICS, "synthetic-monitor",
				"metric-set-123", "Synthetic metrics", evidenceAt, "abc123", evidenceAt), evidenceAt);

		Incident saved = incidentRepository.save(incident);
		Incident loaded = incidentRepository.findById(saved.id()).orElseThrow();

		assertEquals(saved.id(), loaded.id());
		assertEquals(IncidentStatus.OPEN, loaded.status());
		assertEquals(Environment.QA, loaded.environment());
		assertEquals(IncidentCategory.APPLICATION, loaded.category());
		assertEquals(IncidentSeverity.SEV2, loaded.severity());
		assertEquals(IncidentPriority.P2, loaded.priority());
		assertEquals(ClassificationProvenance.HUMAN, loaded.categoryProvenance());
		assertEquals(ClassificationProvenance.SOURCE_SYSTEM, loaded.priorityProvenance());
		assertEquals(1, loaded.evidenceReferences().size());
		assertEquals("metric-set-123", loaded.evidenceReferences().get(0).resourceReference());
	}

	@Test
	void rejectsDuplicateSourceAndExternalReference() {
		String externalReference = "SIM-" + UUID.randomUUID();
		Instant createdAt = Instant.parse("2026-12-30T11:00:00Z");
		incidentRepository.save(Incident.create(
				UUID.randomUUID(), externalReference, "First synthetic incident", null,
				IncidentSource.SIMULATOR, null, null, null, null, null, null,
				null, null, null, null, createdAt, null, null));

		assertThrows(DataIntegrityViolationException.class, () -> incidentRepository.save(Incident.create(
				UUID.randomUUID(), externalReference, "Second synthetic incident", null,
				IncidentSource.SIMULATOR, null, null, null, null, null, null,
				null, null, null, null, createdAt, null, null)));
	}

	@Test
	void rejectsStaleOptimisticLockUpdate() {
		Instant createdAt = Instant.parse("2026-12-30T12:00:00Z");
		Incident saved = incidentRepository.save(Incident.create(
				UUID.randomUUID(), null, "Synthetic optimistic-lock incident", null,
				IncidentSource.SIMULATOR, null, null, null, null, null, null,
				null, null, null, null, createdAt, null, null));

		IncidentEntity first = incidentJpaRepository.findById(saved.id()).orElseThrow();
		IncidentEntity stale = incidentJpaRepository.findById(saved.id()).orElseThrow();

		first.setUpdatedAt(createdAt.plusSeconds(10));
		first.setStatus(IncidentStatus.TRIAGING);
		incidentJpaRepository.saveAndFlush(first);

		stale.setUpdatedAt(createdAt.plusSeconds(11));
		stale.setStatus(IncidentStatus.UNDER_INVESTIGATION);
		assertThrows(ObjectOptimisticLockingFailureException.class,
				() -> incidentJpaRepository.saveAndFlush(stale));
	}
}
