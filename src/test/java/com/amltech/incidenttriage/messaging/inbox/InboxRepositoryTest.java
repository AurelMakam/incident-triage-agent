package com.amltech.incidenttriage.messaging.inbox;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class InboxRepositoryTest {

	private static final String CONSUMER = "incident-orchestrator-v1";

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
	private InboxRepository inboxRepository;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@BeforeEach
	void cleanDatabase() {
		flyway.migrate();
		jdbcTemplate.update("delete from inbox_event");
	}

	@Test
	void firstReservationIsInsertedAndCountsOnce() {
		UUID eventId = UUID.randomUUID();
		UUID incidentId = UUID.randomUUID();
		InboxReservation first = inboxRepository.reserve(CONSUMER, eventId,
				"incident.received", "a".repeat(64), incidentId);

		assertTrue(first.inserted());
		assertEquals(InboxOutcome.RESERVED, first.outcome());
		assertEquals(1, countRows());
	}

	@Test
	void matchingDuplicateIsNoOpAndConflictingPayloadIsRejected() {
		UUID eventId = UUID.randomUUID();
		UUID incidentId = UUID.randomUUID();
		inboxRepository.reserve(CONSUMER, eventId, "incident.received", "b".repeat(64), incidentId);

		InboxReservation duplicate = inboxRepository.reserve(CONSUMER, eventId,
				"incident.received", "b".repeat(64), incidentId);
		assertTrue(duplicate.duplicate());

		InboxReservation conflict = inboxRepository.reserve(CONSUMER, eventId,
				"incident.received", "c".repeat(64), incidentId);
		assertEquals(InboxReservationType.CONFLICT, conflict.type());
		assertEquals(1, countRows());
	}

	@Test
	void concurrentIdenticalReservationsProduceOneRow() throws Exception {
		UUID eventId = UUID.randomUUID();
		UUID incidentId = UUID.randomUUID();
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			Future<InboxReservation> first = executor.submit(() -> inboxRepository.reserve(
					CONSUMER, eventId, "incident.received", "d".repeat(64), incidentId));
			Future<InboxReservation> second = executor.submit(() -> inboxRepository.reserve(
					CONSUMER, eventId, "incident.received", "d".repeat(64), incidentId));

			assertEquals(1,
					(first.get().inserted() ? 1 : 0) + (second.get().inserted() ? 1 : 0));
			assertEquals(1, countRows());
		} finally {
			executor.shutdownNow();
		}
	}

	@Test
	void completedOutcomeIsCommittedAndDuplicateDoesNoSideEffect() {
		UUID eventId = UUID.randomUUID();
		UUID incidentId = UUID.randomUUID();
		inboxRepository.reserve(CONSUMER, eventId, "incident.received", "e".repeat(64), incidentId);

		assertTrue(inboxRepository.complete(CONSUMER, eventId, InboxOutcome.PROCESSED, null));
		InboxReservation duplicate = inboxRepository.reserve(CONSUMER, eventId,
				"incident.received", "e".repeat(64), incidentId);

		assertTrue(duplicate.duplicate());
		assertEquals(InboxOutcome.PROCESSED, duplicate.outcome());
		assertEquals(1, countRows());
	}

	@Test
	void rollbackRemovesReservationAndAllowsRetry() {
		UUID eventId = UUID.randomUUID();
		UUID incidentId = UUID.randomUUID();
		TransactionTemplate transaction = new TransactionTemplate(transactionManager);
		transaction.executeWithoutResult(status -> {
			InboxReservation reservation = inboxRepository.reserve(CONSUMER, eventId,
					"incident.received", "f".repeat(64), incidentId);
			assertTrue(reservation.inserted());
			status.setRollbackOnly();
		});
		assertEquals(0, countRows());

		InboxReservation retry = inboxRepository.reserve(CONSUMER, eventId,
				"incident.received", "f".repeat(64), incidentId);
		assertTrue(retry.inserted());
		assertEquals(1, countRows());
	}

	@Test
	void conflictingKeyForSameEventIdIsRejected() {
		UUID eventId = UUID.randomUUID();
		inboxRepository.reserve(CONSUMER, eventId, "incident.received", "1".repeat(64), UUID.randomUUID());
		InboxReservation conflict = inboxRepository.reserve(CONSUMER, eventId,
				"incident.received", "1".repeat(64), UUID.randomUUID());

		assertEquals(InboxReservationType.CONFLICT, conflict.type());
		assertEquals(1, countRows());
	}

	private int countRows() {
		return jdbcTemplate.queryForObject("select count(*) from inbox_event", Integer.class);
	}
}
