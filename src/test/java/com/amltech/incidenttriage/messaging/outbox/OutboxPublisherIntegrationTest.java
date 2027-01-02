package com.amltech.incidenttriage.messaging.outbox;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
		"messaging.outbox.enabled=true",
		"messaging.outbox.poll-interval=1h",
		"messaging.outbox.batch-size=5",
		"messaging.outbox.lease-duration=60s",
		"messaging.outbox.send-deadline=10s",
		"messaging.outbox.max-attempts=10"
})
@Testcontainers(disabledWithoutDocker = true)
@ActiveProfiles("kafka")
class OutboxPublisherIntegrationTest {

	@Container
	static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.7")
			.withDatabaseName("incident_triage")
			.withUsername("test")
			.withPassword("test");

	@Container
	static final KafkaContainer kafka = new KafkaContainer("apache/kafka:4.4.0");

	@DynamicPropertySource
	static void configure(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", postgres::getJdbcUrl);
		registry.add("spring.datasource.username", postgres::getUsername);
		registry.add("spring.datasource.password", postgres::getPassword);
		registry.add("spring.kafka.bootstrap-servers", kafka::getBootstrapServers);
	}

	@Autowired
	private Flyway flyway;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private OutboxPublisher publisher;

	@Autowired
	private ObjectMapper objectMapper;

	@BeforeEach
	void cleanDatabase() {
		flyway.migrate();
		jdbcTemplate.update("delete from outbox_event");
	}

	@Test
	void malformedStoredEventIsTerminalFailedWithoutPublishing() {
		UUID eventId = UUID.randomUUID();
		UUID incidentId = UUID.randomUUID();
		jdbcTemplate.update("""
			INSERT INTO outbox_event
				(id, aggregate_type, aggregate_id, event_type, payload, occurred_at)
			VALUES (?, 'Incident', ?, 'unsupported.event', '{"broken":true}'::jsonb, ?)
			""", eventId, incidentId, java.sql.Timestamp.from(Instant.parse("2027-01-01T10:00:00Z")));

		publisher.publishDueRows();

		assertEquals(1, jdbcTemplate.queryForObject("""
			SELECT count(*) FROM outbox_event
			WHERE id = ? AND published_at IS NULL AND failed_at IS NOT NULL
			  AND failure_code = 'INVALID_STORED_EVENT'
			""", Integer.class, eventId));
	}

	@Test
	void publishesSavedPayloadWithStableEventIdAndIncidentKey() throws Exception {
		UUID incidentId = UUID.randomUUID();
		UUID eventId = UUID.randomUUID();
		String payload = """
			{
			  "eventId":"%s",
			  "eventType":"incident.received",
			  "eventVersion":1,
			  "occurredAt":"2027-01-01T10:00:00Z",
			  "producer":"incident-api",
			  "aggregateType":"Incident",
			  "aggregateId":"%s",
			  "correlationId":"corr-publisher-test",
			  "causationId":null,
			  "payload":{"incidentId":"%s","source":"SIMULATOR","environment":"QA","evidenceReferenceIds":[]}
			}
			""".formatted(eventId, incidentId, incidentId);
		jdbcTemplate.update("""
			INSERT INTO outbox_event
				(id, aggregate_type, aggregate_id, event_type, payload, occurred_at)
			VALUES (?, 'Incident', ?, 'incident.received', ?::jsonb, ?)
			""", eventId, incidentId, payload, java.sql.Timestamp.from(Instant.parse("2027-01-01T10:00:00Z")));

		publisher.publishDueRows();

		assertNotNull(jdbcTemplate.queryForObject(
				"select published_at from outbox_event where id = ?", java.sql.Timestamp.class, eventId));

		try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(Map.of(
				ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers(),
				ConsumerConfig.GROUP_ID_CONFIG, "publisher-test-" + UUID.randomUUID(),
				ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName(),
				ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName(),
				ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest"))) {
			consumer.subscribe(List.of("incident.received.v1"));
			var records = consumer.poll(Duration.ofSeconds(10));
			var record = records.iterator().hasNext() ? records.iterator().next() : null;
			assertNotNull(record);
			assertEquals(incidentId.toString(), record.key());
			JsonNode received = objectMapper.readTree(record.value());
			assertEquals(eventId.toString(), received.path("eventId").asText());
			assertEquals(incidentId.toString(), received.path("aggregateId").asText());
		}
	}
}
