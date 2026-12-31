package com.amltech.incidenttriage.incident.infrastructure.persistence;

import com.amltech.incidenttriage.messaging.outbox.OutboxRepository;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.postgresql.util.PGobject;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** JDBC implementation that durably inserts unpublished outbox events. */
@Repository
public class JdbcOutboxRepository implements OutboxRepository {

	private final JdbcTemplate jdbcTemplate;

	/** Creates the repository with the application's JDBC template. */
	public JdbcOutboxRepository(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	/** {@inheritDoc} */
	@Override
	public void insert(UUID eventId, String aggregateType, UUID aggregateId,
			String eventType, String payloadJson, Instant occurredAt) {
		PGobject payload = new PGobject();
		payload.setType("jsonb");
		try {
			payload.setValue(payloadJson);
		} catch (java.sql.SQLException exception) {
			throw new IllegalArgumentException("Invalid outbox JSON payload", exception);
		}

		jdbcTemplate.update("""
			INSERT INTO outbox_event
				(id, aggregate_type, aggregate_id, event_type, payload, occurred_at)
			VALUES (?, ?, ?, ?, ?, ?)
			""", eventId, aggregateType, aggregateId, eventType, payload, Timestamp.from(occurredAt));
	}
}
