package com.amltech.incidenttriage.messaging.outbox;

import com.amltech.incidenttriage.incident.application.IncidentReceivedEventSchemaValidator;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Scheduled Kafka publisher for durably claimed incident outbox rows. */
@Component
@Profile("kafka")
@ConditionalOnProperty(name = "messaging.outbox.enabled", havingValue = "true")
@EnableConfigurationProperties(OutboxPublisherProperties.class)
public class OutboxPublisher {

	private static final String RECEIVED_TOPIC = "incident.received.v1";

	private final OutboxRepository outboxRepository;
	private final KafkaTemplate<String, String> kafkaTemplate;
	private final IncidentReceivedEventSchemaValidator schemaValidator;
	private final ObjectMapper objectMapper;
	private final OutboxPublisherProperties properties;
	private final AtomicBoolean running = new AtomicBoolean();
	private final AtomicBoolean shuttingDown = new AtomicBoolean();

	/** Creates the publisher with its database, schema, mapper, Kafka, and timing dependencies. */
	@Autowired
	public OutboxPublisher(
			OutboxRepository outboxRepository,
			KafkaTemplate<String, String> kafkaTemplate,
			IncidentReceivedEventSchemaValidator schemaValidator,
			ObjectMapper objectMapper,
			OutboxPublisherProperties properties
	) {
		this.outboxRepository = outboxRepository;
		this.kafkaTemplate = kafkaTemplate;
		this.schemaValidator = schemaValidator;
		this.objectMapper = objectMapper;
		this.properties = properties;
	}

	/** Polls for and publishes due outbox rows without overlapping executions. */
	@Scheduled(fixedDelayString = "${messaging.outbox.poll-interval:1s}")
	public void publishDueRows() {
		if (shuttingDown.get() || !running.compareAndSet(false, true)) {
			return;
		}
		try {
			outboxRepository.recoverExpiredOrExhausted(properties.maxAttempts());
			List<OutboxClaim> claims = outboxRepository.claimDue(
					properties.batchSize(), properties.leaseDuration(), properties.maxAttempts());
			for (OutboxClaim claim : claims) {
				if (shuttingDown.get()) {
					return;
				}
				publishOne(claim);
			}
		} finally {
			running.set(false);
		}
	}

	/** Prevents new claims during application shutdown. */
	@PreDestroy
	public void stopClaiming() {
		shuttingDown.set(true);
	}

	private void publishOne(OutboxClaim claim) {
		String key;
		try {
			schemaValidator.validate(claim.payload());
			JsonNode root = objectMapper.readTree(claim.payload());
			key = validateStoredRow(claim, root);
		} catch (RuntimeException exception) {
			outboxRepository.markFailed(claim.id(), claim.claimToken(),
					"INVALID_STORED_EVENT", sanitize(exception.getMessage()));
			return;
		}

		try {
			kafkaTemplate.send(RECEIVED_TOPIC, key, claim.payload())
					.get(properties.sendDeadline().toMillis(), TimeUnit.MILLISECONDS);
			outboxRepository.markPublished(claim.id(), claim.claimToken());
		} catch (TimeoutException exception) {
			retryAfterFailure(claim, "SEND_TIMEOUT", "Kafka acknowledgement deadline exceeded");
		} catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			retryAfterFailure(claim, "SEND_INTERRUPTED", "Kafka send interrupted");
		} catch (ExecutionException exception) {
			retryAfterFailure(claim, "SEND_FAILED", "Kafka broker did not acknowledge the send");
		}
	}

	private String validateStoredRow(OutboxClaim claim, JsonNode root) {
		if (!"incident.received".equals(claim.eventType())
				|| !"Incident".equals(claim.aggregateType())) {
			throw new IllegalArgumentException("Unsupported outbox event metadata");
		}
		UUID eventId = UUID.fromString(root.path("eventId").asText());
		UUID aggregateId = UUID.fromString(root.path("aggregateId").asText());
		UUID payloadIncidentId = UUID.fromString(root.path("payload").path("incidentId").asText());
		if (!claim.id().equals(eventId)
				|| !claim.aggregateId().equals(aggregateId)
				|| !aggregateId.equals(payloadIncidentId)
				|| !"incident.received".equals(root.path("eventType").asText())
				|| root.path("eventVersion").asInt(-1) != 1
				|| !"Incident".equals(root.path("aggregateType").asText())) {
			throw new IllegalArgumentException("Outbox row and envelope metadata do not match");
		}
		return payloadIncidentId.toString();
	}

	private void retryAfterFailure(OutboxClaim claim, String code, String message) {
		Duration backoff = Duration.ofMillis(Math.min(60_000L,
				1_000L * (1L << Math.min(claim.publishAttempts(), 6))));
		long jitterMillis = ThreadLocalRandom.current().nextLong(250L);
		Instant nextAttemptAt = Instant.now().plus(backoff).plusMillis(jitterMillis);
		outboxRepository.markRetry(claim.id(), claim.claimToken(), nextAttemptAt,
				code, message, properties.maxAttempts());
	}

	private String sanitize(String message) {
		if (message == null || message.isBlank()) {
			return "Stored event validation failed";
		}
		String normalized = message.replaceAll("\\s+", " ").trim();
		return normalized.substring(0, Math.min(normalized.length(), 500));
	}
}
