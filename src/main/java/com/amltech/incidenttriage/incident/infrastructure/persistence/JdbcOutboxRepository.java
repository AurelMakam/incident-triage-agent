package com.amltech.incidenttriage.incident.infrastructure.persistence;

import com.amltech.incidenttriage.messaging.outbox.OutboxRepository;
import com.amltech.incidenttriage.messaging.outbox.OutboxClaim;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.postgresql.util.PGobject;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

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

	/** {@inheritDoc} */
	@Override
	@Transactional
	public List<OutboxClaim> claimDue(int batchSize, Duration leaseDuration, int maxAttempts) {
		if (batchSize < 1) {
			throw new IllegalArgumentException("batchSize must be positive");
		}
		if (leaseDuration.isNegative() || leaseDuration.isZero()) {
			throw new IllegalArgumentException("leaseDuration must be positive");
		}
		if (maxAttempts < 1) {
			throw new IllegalArgumentException("maxAttempts must be positive");
		}

		UUID claimToken = UUID.randomUUID();
		long leaseMillis = leaseDuration.toMillis();
		return jdbcTemplate.query("""
			WITH candidates AS (
				SELECT id
				FROM outbox_event
				WHERE published_at IS NULL
				  AND failed_at IS NULL
				  AND next_attempt_at <= clock_timestamp()
				  AND (claim_until IS NULL OR claim_until <= clock_timestamp())
				  AND publish_attempts < ?
				ORDER BY next_attempt_at, occurred_at, id
				LIMIT ?
				FOR UPDATE SKIP LOCKED
			)
			UPDATE outbox_event o
			SET claim_token = ?,
				claim_until = clock_timestamp() + (? * interval '1 millisecond'),
				publish_attempts = publish_attempts + 1
			FROM candidates c
			WHERE o.id = c.id
			RETURNING o.id, o.claim_token, o.aggregate_type, o.aggregate_id,
				o.event_type, o.payload::text, o.occurred_at, o.publish_attempts
			""", this::mapClaim, maxAttempts, batchSize, claimToken, leaseMillis);
	}

	/** {@inheritDoc} */
	@Override
	@Transactional
	public boolean markPublished(UUID id, UUID claimToken) {
		int updated = jdbcTemplate.update("""
			UPDATE outbox_event
			SET published_at = clock_timestamp(),
				claim_token = NULL,
				claim_until = NULL,
				last_error = NULL,
				failure_code = NULL
			WHERE id = ? AND claim_token = ?
			  AND published_at IS NULL AND failed_at IS NULL
			""", id, claimToken);
		return updated == 1;
	}

	/** {@inheritDoc} */
	@Override
	@Transactional
	public boolean markRetry(UUID id, UUID claimToken, Instant nextAttemptAt,
			String failureCode, String lastError, int maxAttempts) {
		int updated = jdbcTemplate.update("""
			UPDATE outbox_event
			SET next_attempt_at = CASE
					WHEN publish_attempts >= ? THEN next_attempt_at
					ELSE ? END,
				failed_at = CASE
					WHEN publish_attempts >= ? THEN clock_timestamp()
					ELSE NULL END,
				claim_token = NULL,
				claim_until = NULL,
				failure_code = ?,
				last_error = ?
			WHERE id = ? AND claim_token = ?
			  AND published_at IS NULL AND failed_at IS NULL
			""", maxAttempts, Timestamp.from(nextAttemptAt), maxAttempts,
				failureCode, lastError, id, claimToken);
		return updated == 1;
	}

	/** {@inheritDoc} */
	@Override
	@Transactional
	public boolean markFailed(UUID id, UUID claimToken, String failureCode, String lastError) {
		int updated = jdbcTemplate.update("""
			UPDATE outbox_event
			SET failed_at = clock_timestamp(),
				claim_token = NULL,
				claim_until = NULL,
				failure_code = ?,
				last_error = ?
			WHERE id = ? AND claim_token = ?
			  AND published_at IS NULL AND failed_at IS NULL
			""", failureCode, lastError, id, claimToken);
		return updated == 1;
	}

	/** {@inheritDoc} */
	@Override
	@Transactional
	public int recoverExpiredOrExhausted(int maxAttempts) {
		return jdbcTemplate.update("""
			UPDATE outbox_event
			SET failed_at = clock_timestamp(),
				claim_token = NULL,
				claim_until = NULL,
				failure_code = 'MAX_ATTEMPTS',
				last_error = 'Outbox publish attempts exhausted after lease expiration'
			WHERE published_at IS NULL
			  AND failed_at IS NULL
			  AND publish_attempts >= ?
			  AND (claim_until IS NULL OR claim_until <= clock_timestamp())
			""", maxAttempts);
	}

	private OutboxClaim mapClaim(ResultSet resultSet, int rowNumber) throws SQLException {
		Timestamp occurredAt = resultSet.getTimestamp("occurred_at");
		return new OutboxClaim(
				resultSet.getObject("id", UUID.class),
				resultSet.getObject("claim_token", UUID.class),
				resultSet.getString("aggregate_type"),
				resultSet.getObject("aggregate_id", UUID.class),
				resultSet.getString("event_type"),
				resultSet.getString("payload"),
				occurredAt == null ? null : occurredAt.toInstant(),
				resultSet.getInt("publish_attempts")
		);
	}
}
