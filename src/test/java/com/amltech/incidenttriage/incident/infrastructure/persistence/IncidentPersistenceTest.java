package com.amltech.incidenttriage.incident.infrastructure.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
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
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import jakarta.persistence.EntityManagerFactory;
import org.flywaydb.core.Flyway;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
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

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Autowired
	private EntityManagerFactory entityManagerFactory;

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
		assertTrue(flyway.info().current().getVersion().toString().equals("3"));
	}

	@Test
	void jpaTransactionManagerUsesJdbcDatasource() {
		JpaTransactionManager jpaTransactionManager = assertInstanceOf(JpaTransactionManager.class, transactionManager);
		assertSame(jdbcTemplate.getDataSource(), jpaTransactionManager.getDataSource());
	}

	@Test
	void deferredForeignKeyRejectsOrphanAtCommit() {
		String key = "orphan-" + UUID.randomUUID();
		UUID incidentId = UUID.randomUUID();
		RuntimeException failure = assertThrows(RuntimeException.class,
				() -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
					insertReservation(key, incidentId);
					assertEquals(1, countReservations(key));
				}));
		Throwable cause = failure;
		while (cause.getCause() != null) {
			cause = cause.getCause();
		}
		assertEquals("23503", assertInstanceOf(SQLException.class, cause).getSQLState());
		assertEquals(0, countReservations(key));
	}

	@Test
	void deferredForeignKeyAllowsReservationBeforeIncident() {
		String key = "reservation-first-" + UUID.randomUUID();
		UUID incidentId = UUID.randomUUID();
		Instant createdAt = Instant.parse("2026-12-30T10:00:00Z");
		new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
			insertReservation(key, incidentId);
			assertEquals(1, countReservations(key));
			incidentRepository.save(Incident.create(
					incidentId, null, "Synthetic deferred FK incident", null,
					IncidentSource.SIMULATOR, null, null, null, null, null, null,
					null, null, null, null, createdAt, null, null));
		});
		assertEquals(1, countReservations(key));
		assertTrue(incidentRepository.findById(incidentId).isPresent());
	}

	private void insertReservation(String key, UUID incidentId) {
		jdbcTemplate.update("""
			INSERT INTO intake_idempotency_record
				(scope, idempotency_key, request_fingerprint, incident_id, event_id)
			VALUES ('LOCAL', ?, ?, ?, ?)
			""", key, "0".repeat(64), incidentId, UUID.randomUUID());
	}

	private int countReservations(String key) {
		return jdbcTemplate.queryForObject(
				"select count(*) from intake_idempotency_record where scope = 'LOCAL' and idempotency_key = ?",
				Integer.class, key);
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
	void evidenceOrderingIsStableForSingleAndBatchedReads() {
		Instant observedAt = Instant.parse("2040-01-01T10:00:00Z");
		UUID firstId = UUID.fromString("00000000-0000-4000-8000-000000000001");
		UUID secondId = UUID.fromString("00000000-0000-4000-8000-000000000002");
		UUID thirdId = UUID.fromString("00000000-0000-4000-8000-000000000003");
		UUID lastId = UUID.fromString("00000000-0000-4000-8000-000000000004");
		Incident incident = Incident.create(UUID.randomUUID(), null, "Synthetic ordered evidence", null,
				IncidentSource.SIMULATOR, null, null, null, null, null, null,
				null, null, null, observedAt, observedAt, null, null);
		incident.addEvidenceReference(EvidenceReference.create(thirdId, incident.id(), EvidenceType.LOGS,
				null, "synthetic-third", null, observedAt.plusSeconds(1), null, observedAt), observedAt);
		incident.addEvidenceReference(EvidenceReference.create(secondId, incident.id(), EvidenceType.LOGS,
				null, "synthetic-second", null, observedAt, null, observedAt), observedAt);
		incident.addEvidenceReference(EvidenceReference.create(firstId, incident.id(), EvidenceType.LOGS,
				null, "synthetic-first", null, observedAt, null, observedAt), observedAt);
		incident.addEvidenceReference(EvidenceReference.create(lastId, incident.id(), EvidenceType.LOGS,
				null, "synthetic-last", null, null, null, observedAt), observedAt);
		incidentRepository.save(incident);
		for (int index = 0; index < 4; index++) {
			incidentRepository.save(Incident.create(UUID.randomUUID(), null, "Synthetic batch incident", null,
					IncidentSource.SIMULATOR, null, null, null, null, null, null,
					null, null, null, observedAt, observedAt, null, null));
		}
		List<UUID> expected = List.of(firstId, secondId, thirdId, lastId);

		var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
		boolean statisticsEnabled = statistics.isStatisticsEnabled();
		statistics.setStatisticsEnabled(true);
		try {
			statistics.clear();
			var page = incidentRepository.search(null, null, null, observedAt, observedAt, PageRequest.of(0, 5));
			assertEquals(5, page.getContent().size());
			assertTrue(statistics.getPrepareStatementCount() <= 3);
			Incident fromSearch = page.getContent().stream()
					.filter(item -> item.id().equals(incident.id())).findFirst().orElseThrow();
			assertEquals(expected, fromSearch.evidenceReferences().stream().map(EvidenceReference::id).toList());
			Incident fromSingleRead = incidentRepository.findById(incident.id()).orElseThrow();
			assertEquals(expected, fromSingleRead.evidenceReferences().stream().map(EvidenceReference::id).toList());
		} finally {
			statistics.setStatisticsEnabled(statisticsEnabled);
		}
	}

	@Test
	void currentlyStaleDomainAggregateCanOverwriteACommittedTransition() {
		Instant createdAt = Instant.parse("2026-12-30T12:00:00Z");
		Incident initial = incidentRepository.save(Incident.create(
				UUID.randomUUID(), null, "Synthetic stale domain incident", null,
				IncidentSource.SIMULATOR, null, null, null, null, null, null,
				null, null, null, null, createdAt, null, null));
		Incident first = incidentRepository.findById(initial.id()).orElseThrow();
		Incident stale = incidentRepository.findById(initial.id()).orElseThrow();
		first.cancel(createdAt.plusSeconds(1));
		incidentRepository.save(first);
		stale.beginTriaging(createdAt.plusSeconds(2));
		incidentRepository.save(stale);
		assertEquals(IncidentStatus.TRIAGING, incidentRepository.findById(initial.id()).orElseThrow().status());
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
