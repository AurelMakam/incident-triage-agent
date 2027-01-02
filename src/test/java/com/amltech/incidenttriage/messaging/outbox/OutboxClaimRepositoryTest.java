package com.amltech.incidenttriage.messaging.outbox;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
class OutboxClaimRepositoryTest {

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
	private OutboxRepository outboxRepository;

	@BeforeEach
	void cleanDatabase() {
		flyway.migrate();
		jdbcTemplate.update("delete from outbox_event");
	}

	@Test
	void v4MigratesExistingRowsWithoutChangingMetadata() {
		UUID id = UUID.randomUUID();
		Instant occurredAt = Instant.parse("2026-12-30T10:00:00Z");
		jdbcTemplate.update("""
			INSERT INTO outbox_event
				(id, aggregate_type, aggregate_id, event_type, payload, occurred_at,
				 published_at, publish_attempts, last_error)
			VALUES (?, 'Incident', ?, 'incident.received', '{}'::jsonb, ?, NULL, 3, 'old error')
			""", id, UUID.randomUUID(), Timestamp.from(occurredAt));

		assertEquals("5", flyway.info().current().getVersion().toString());
		assertEquals(1, jdbcTemplate.queryForObject("""
			SELECT count(*) FROM outbox_event
			WHERE id = ? AND publish_attempts = 3 AND last_error = 'old error'
			  AND published_at IS NULL AND failed_at IS NULL
			  AND next_attempt_at <= clock_timestamp()
			""", Integer.class, id));
	}

	@Test
	void claimsOnlyEligibleDueRowsAndPreventsDuplicateClaim() {
		UUID due = insertEvent(Instant.now().minusSeconds(10), 0, null, null, null);
		insertEvent(Instant.now().plusSeconds(60), 0, null, null, null);

		var claims = outboxRepository.claimDue(5, Duration.ofSeconds(60), 10);
		assertEquals(1, claims.size());
		assertEquals(due, claims.get(0).id());

		assertTrue(outboxRepository.claimDue(5, Duration.ofSeconds(60), 10).isEmpty());
	}

	@Test
	void leasedClaimCanExpireAndBeReclaimedWithNewToken() {
		UUID id = insertEvent(Instant.now().minusSeconds(10), 0, null, null, null);
		var first = outboxRepository.claimDue(1, Duration.ofMillis(1), 10).get(0);
		jdbcTemplate.update("UPDATE outbox_event SET claim_until = clock_timestamp() - interval '1 second' WHERE id = ?", id);

		var reclaimed = outboxRepository.claimDue(1, Duration.ofSeconds(60), 10).get(0);
		assertEquals(id, reclaimed.id());
		assertNotEquals(first.claimToken(), reclaimed.claimToken());
		assertEquals(2, reclaimed.publishAttempts());
		assertFalse(outboxRepository.markPublished(id, first.claimToken()));
		assertTrue(outboxRepository.markPublished(id, reclaimed.claimToken()));
	}

	@Test
	void markRetryPersistsBackoffAndMarkFailedTerminatesAtMaximum() {
		UUID id = insertEvent(Instant.now().minusSeconds(10), 0, null, null, null);
		var claim = outboxRepository.claimDue(1, Duration.ofSeconds(60), 1).get(0);
		Instant nextAttempt = Instant.now().plusSeconds(30);

		assertTrue(outboxRepository.markRetry(id, claim.claimToken(), nextAttempt,
				"BROKER_TIMEOUT", "broker unavailable", 1));
		assertEquals(1, jdbcTemplate.queryForObject("""
			SELECT count(*) FROM outbox_event
			WHERE id = ? AND failed_at IS NOT NULL AND claim_token IS NULL
			  AND failure_code = 'BROKER_TIMEOUT' AND last_error = 'broker unavailable'
			""", Integer.class, id));
	}

	@Test
	void markRetrySchedulesBelowMaximumAttemptWithoutClaim() {
		UUID id = insertEvent(Instant.now().minusSeconds(10), 0, null, null, null);
		var claim = outboxRepository.claimDue(1, Duration.ofSeconds(60), 10).get(0);
		Instant nextAttempt = Instant.now().plusSeconds(30);

		assertTrue(outboxRepository.markRetry(id, claim.claimToken(), nextAttempt,
				"BROKER_TIMEOUT", "broker unavailable", 10));
		Integer count = jdbcTemplate.queryForObject(
				"SELECT count(*) FROM outbox_event WHERE id = ? AND failed_at IS NULL "
						+ "AND claim_token IS NULL AND next_attempt_at >= ? "
						+ "AND failure_code = 'BROKER_TIMEOUT'",
				Integer.class, id, Timestamp.from(Instant.now().plusSeconds(29)));
		assertEquals(1, count);
	}

	@Test
	void recoversExpiredExhaustedClaimAsTerminalFailed() {
		UUID id = insertEvent(Instant.now().minusSeconds(10), 10, null, null,
				Timestamp.from(Instant.now().minusSeconds(1)));
		assertEquals(1, outboxRepository.recoverExpiredOrExhausted(10));
		assertEquals(1, jdbcTemplate.queryForObject("""
			SELECT count(*) FROM outbox_event
			WHERE id = ? AND failed_at IS NOT NULL AND claim_token IS NULL
			  AND failure_code = 'MAX_ATTEMPTS'
			""", Integer.class, id));
	}

	@Test
	void terminalPublishedAndFailedRowsAreNotClaimed() {
		insertEvent(Instant.now().minusSeconds(10), 0, Timestamp.from(Instant.now()), null, null);
		insertEvent(Instant.now().minusSeconds(10), 2, null, Timestamp.from(Instant.now()), null);
		assertTrue(outboxRepository.claimDue(5, Duration.ofSeconds(60), 10).isEmpty());
	}

	private UUID insertEvent(Instant occurredAt, int attempts, Timestamp publishedAt,
			Timestamp failedAt, Timestamp claimUntil) {
		UUID id = UUID.randomUUID();
		UUID claimToken = claimUntil == null ? null : UUID.randomUUID();
		jdbcTemplate.update("""
			INSERT INTO outbox_event
				(id, aggregate_type, aggregate_id, event_type, payload, occurred_at,
				 published_at, publish_attempts, failed_at, claim_token, claim_until,
				 next_attempt_at)
			VALUES (?, 'Incident', ?, 'incident.received', '{}'::jsonb, ?, ?, ?, ?, ?, ?, ?)
			""", id, UUID.randomUUID(), Timestamp.from(occurredAt), publishedAt,
				attempts, failedAt, claimToken, claimUntil, Timestamp.from(occurredAt));
		return id;
	}
}
