package com.amltech.incidenttriage.incident.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.amltech.incidenttriage.incident.domain.Environment;
import com.amltech.incidenttriage.incident.domain.EvidenceType;
import com.amltech.incidenttriage.incident.domain.IncidentStatus;
import com.amltech.incidenttriage.incident.domain.IncidentSource;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class IncidentIntakeServiceTest {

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
	private IncidentIntakeService intakeService;

	@Autowired
	private IncidentRepository incidentRepository;

	@BeforeEach
	void cleanDatabase() {
		flyway.migrate();
		dropFailureTriggers();
		jdbcTemplate.update("delete from outbox_event");
		jdbcTemplate.update("delete from intake_idempotency_record");
		jdbcTemplate.update("delete from evidence_reference");
		jdbcTemplate.update("delete from incident");
	}

	@Test
	void firstRequestCreatesExactlyOneIncidentEvidenceAndOutboxRowAndReplayCreatesNone() {
		flyway.migrate();
		IncidentIntakeCommand command = command("intake-success", "SIM-INTAKE-1");

		IncidentIntakeResult first = intakeService.accept(command);
		IncidentIntakeResult replay = intakeService.accept(command);

		assertTrue(!first.replayed());
		assertTrue(replay.replayed());
		assertEquals(first.incidentId(), replay.incidentId());
		assertEquals(1, jdbcTemplate.queryForObject("select count(*) from incident", Integer.class));
		assertEquals(1, jdbcTemplate.queryForObject("select count(*) from evidence_reference", Integer.class));
		assertEquals(1, jdbcTemplate.queryForObject("select count(*) from intake_idempotency_record", Integer.class));
		assertEquals(1, jdbcTemplate.queryForObject("select count(*) from outbox_event where published_at is null", Integer.class));
	}

	@Test
	void replayReturnsOriginalAcceptedStatusAfterIncidentTransitions() {
		IncidentIntakeCommand command = command("intake-status-replay", "SIM-STATUS-REPLAY");
		IncidentIntakeResult first = intakeService.accept(command);
		var incident = incidentRepository.findById(first.incidentId()).orElseThrow();
		incident.beginTriaging(incident.updatedAt().plusSeconds(1));
		incidentRepository.save(incident);

		IncidentIntakeResult replay = intakeService.accept(command);

		assertEquals(IncidentStatus.OPEN, replay.status());
		assertTrue(replay.replayed());
	}

	@Test
	void incidentWriteFailureRollsBackIdempotencyAndOutbox() {
		jdbcTemplate.execute("""
			CREATE OR REPLACE FUNCTION fail_incident_insert() RETURNS trigger AS $$
			BEGIN RAISE EXCEPTION 'forced incident insert failure'; END;
			$$ LANGUAGE plpgsql
			""");
		jdbcTemplate.execute("CREATE TRIGGER incident_insert_failure BEFORE INSERT ON incident FOR EACH ROW EXECUTE FUNCTION fail_incident_insert()");

		assertThrows(RuntimeException.class,
				() -> intakeService.accept(command("roll-back-incident", "SIM-ROLLBACK-INCIDENT")));
		assertRollbackCounts();
	}

	@Test
	void evidenceWriteFailureRollsBackIncidentIdempotencyAndOutbox() {
		jdbcTemplate.execute("""
			CREATE OR REPLACE FUNCTION fail_evidence_insert() RETURNS trigger AS $$
			BEGIN RAISE EXCEPTION 'forced evidence insert failure'; END;
			$$ LANGUAGE plpgsql
			""");
		jdbcTemplate.execute("CREATE TRIGGER evidence_insert_failure BEFORE INSERT ON evidence_reference FOR EACH ROW EXECUTE FUNCTION fail_evidence_insert()");

		assertThrows(RuntimeException.class,
				() -> intakeService.accept(command("roll-back-evidence", "SIM-ROLLBACK-EVIDENCE")));
		assertRollbackCounts();
	}

	@Test
	void outboxWriteFailureRollsBackIncidentEvidenceAndIdempotency() {
		jdbcTemplate.execute("""
			CREATE OR REPLACE FUNCTION fail_outbox_insert() RETURNS trigger AS $$
			BEGIN RAISE EXCEPTION 'forced outbox insert failure'; END;
			$$ LANGUAGE plpgsql
			""");
		jdbcTemplate.execute("CREATE TRIGGER outbox_insert_failure BEFORE INSERT ON outbox_event FOR EACH ROW EXECUTE FUNCTION fail_outbox_insert()");

		assertThrows(RuntimeException.class,
				() -> intakeService.accept(command("roll-back-outbox", "SIM-ROLLBACK-OUTBOX")));
		assertRollbackCounts();
	}

	@Test
	void deferredCommitFailureRollsBackAllWritesAndAllowsRetry() {
		jdbcTemplate.execute("""
			CREATE OR REPLACE FUNCTION fail_outbox_commit() RETURNS trigger AS $$
			BEGIN RAISE EXCEPTION 'forced commit failure'; END;
			$$ LANGUAGE plpgsql
			""");
		jdbcTemplate.execute("""
			CREATE CONSTRAINT TRIGGER outbox_commit_failure AFTER INSERT ON outbox_event
			DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION fail_outbox_commit()
			""");
		IncidentIntakeCommand command = command("roll-back-commit", "SIM-ROLLBACK-COMMIT");

		assertThrows(RuntimeException.class, () -> intakeService.accept(command));
		assertRollbackCounts();
		jdbcTemplate.execute("DROP TRIGGER outbox_commit_failure ON outbox_event");
		intakeService.accept(command);
		assertEquals(1, jdbcTemplate.queryForObject("select count(*) from incident", Integer.class));
		assertEquals(1, jdbcTemplate.queryForObject("select count(*) from evidence_reference", Integer.class));
		assertEquals(1, jdbcTemplate.queryForObject("select count(*) from intake_idempotency_record", Integer.class));
		assertEquals(1, jdbcTemplate.queryForObject("select count(*) from outbox_event", Integer.class));
	}

	@ParameterizedTest
	@ValueSource(strings = {"intake_idempotency_record", "incident", "evidence_reference", "outbox_event"})
	void failureAfterInsertRollsBackAllWritesAndAllowsRetry(String table) {
		jdbcTemplate.execute("""
			CREATE OR REPLACE FUNCTION fail_after_insert() RETURNS trigger AS $$
			BEGIN RAISE EXCEPTION 'forced after-insert failure'; END;
			$$ LANGUAGE plpgsql
			""");
		jdbcTemplate.execute("CREATE TRIGGER after_insert_failure AFTER INSERT ON " + table
				+ " FOR EACH ROW EXECUTE FUNCTION fail_after_insert()");
		IncidentIntakeCommand command = command("roll-back-after-" + table, "SIM-AFTER-" + table);

		assertThrows(RuntimeException.class, () -> intakeService.accept(command));
		assertRollbackCounts();
		jdbcTemplate.execute("DROP TRIGGER after_insert_failure ON " + table);
		intakeService.accept(command);
		assertEquals(1, jdbcTemplate.queryForObject("select count(*) from incident", Integer.class));
		assertEquals(1, jdbcTemplate.queryForObject("select count(*) from evidence_reference", Integer.class));
		assertEquals(1, jdbcTemplate.queryForObject("select count(*) from intake_idempotency_record", Integer.class));
		assertEquals(1, jdbcTemplate.queryForObject("select count(*) from outbox_event", Integer.class));
	}

	@Test
	void changedBodyConflictKeepsOriginalRow() {
		flyway.migrate();
		IncidentIntakeCommand original = command("intake-conflict", "SIM-CONFLICT-1");
		intakeService.accept(original);

		IncidentIntakeCommand changed = new IncidentIntakeCommand(
				"intake-conflict", "other-correlation", "SIM-CONFLICT-1", "Changed synthetic title",
				original.description(), original.source(), original.applicationName(), original.affectedService(),
				original.environment(), original.detectedAt(), original.evidence());

		assertThrows(IntakeIdempotencyConflictException.class, () -> intakeService.accept(changed));
		assertEquals(1, jdbcTemplate.queryForObject("select count(*) from incident", Integer.class));
		assertEquals(1, jdbcTemplate.queryForObject("select count(*) from outbox_event", Integer.class));
	}

	@Test
	void concurrentDuplicatesCreateOneIncidentAndOneOutboxRow() throws Exception {
		flyway.migrate();
		IncidentIntakeCommand command = command("intake-concurrent", "SIM-CONCURRENT-1");
		ExecutorService executor = Executors.newFixedThreadPool(2);

		try {
			Future<IncidentIntakeResult> first = executor.submit(() -> intakeService.accept(command));
			Future<IncidentIntakeResult> second = executor.submit(() -> intakeService.accept(command));
			IncidentIntakeResult firstResult = first.get();
			IncidentIntakeResult secondResult = second.get();

			assertEquals(firstResult.incidentId(), secondResult.incidentId());
			assertEquals(1, jdbcTemplate.queryForObject("select count(*) from incident", Integer.class));
			assertEquals(1, jdbcTemplate.queryForObject("select count(*) from outbox_event", Integer.class));
			assertEquals(1, jdbcTemplate.queryForObject("select count(*) from intake_idempotency_record", Integer.class));
			assertTrue(firstResult.replayed() != secondResult.replayed());
		} finally {
			executor.shutdownNow();
		}
	}

	@Test
	void externalReferenceDuplicateRollsBackIntake() {
		flyway.migrate();
		IncidentIntakeCommand first = command("intake-first", "SIM-DUPLICATE-REF");
		intakeService.accept(first);

		IncidentIntakeCommand duplicate = command("intake-second", "SIM-DUPLICATE-REF");
		assertThrows(RuntimeException.class, () -> intakeService.accept(duplicate));
		assertEquals(1, jdbcTemplate.queryForObject("select count(*) from incident", Integer.class));
		assertEquals(1, jdbcTemplate.queryForObject("select count(*) from evidence_reference", Integer.class));
		assertEquals(1, jdbcTemplate.queryForObject("select count(*) from intake_idempotency_record", Integer.class));
		assertEquals(1, jdbcTemplate.queryForObject("select count(*) from outbox_event", Integer.class));
	}

	private void dropFailureTriggers() {
		jdbcTemplate.execute("DROP TRIGGER IF EXISTS incident_insert_failure ON incident");
		jdbcTemplate.execute("DROP TRIGGER IF EXISTS evidence_insert_failure ON evidence_reference");
		jdbcTemplate.execute("DROP TRIGGER IF EXISTS outbox_insert_failure ON outbox_event");
		jdbcTemplate.execute("DROP TRIGGER IF EXISTS outbox_commit_failure ON outbox_event");
		jdbcTemplate.execute("DROP TRIGGER IF EXISTS after_insert_failure ON intake_idempotency_record");
		jdbcTemplate.execute("DROP TRIGGER IF EXISTS after_insert_failure ON incident");
		jdbcTemplate.execute("DROP TRIGGER IF EXISTS after_insert_failure ON evidence_reference");
		jdbcTemplate.execute("DROP TRIGGER IF EXISTS after_insert_failure ON outbox_event");
	}

	private void assertRollbackCounts() {
		assertEquals(0, jdbcTemplate.queryForObject("select count(*) from incident", Integer.class));
		assertEquals(0, jdbcTemplate.queryForObject("select count(*) from evidence_reference", Integer.class));
		assertEquals(0, jdbcTemplate.queryForObject("select count(*) from intake_idempotency_record", Integer.class));
		assertEquals(0, jdbcTemplate.queryForObject("select count(*) from outbox_event", Integer.class));
	}

	private IncidentIntakeCommand command(String idempotencyKey, String externalReference) {
		Instant detectedAt = Instant.parse("2026-12-30T10:00:00Z");
		Instant observedAt = Instant.parse("2026-12-30T09:59:00Z");
		return new IncidentIntakeCommand(
				idempotencyKey,
				"corr-" + idempotencyKey,
				externalReference,
				"Synthetic payment latency",
				"Synthetic incident description",
				IncidentSource.SIMULATOR,
				"payments-api",
				"payment-processing",
				Environment.QA,
				detectedAt,
				List.of(new IncidentIntakeCommand.EvidenceCommand(
						EvidenceType.METRICS,
						"synthetic-monitor",
						"metric-set-123",
						"Synthetic metrics snapshot",
						observedAt,
						"abc123"
				))
		);
	}
}
