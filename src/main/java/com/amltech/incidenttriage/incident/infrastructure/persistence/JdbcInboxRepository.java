package com.amltech.incidenttriage.incident.infrastructure.persistence;

import com.amltech.incidenttriage.messaging.inbox.InboxOutcome;
import com.amltech.incidenttriage.messaging.inbox.InboxRepository;
import com.amltech.incidenttriage.messaging.inbox.InboxReservation;
import com.amltech.incidenttriage.messaging.inbox.InboxReservationType;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** JDBC implementation of conflict-safe Kafka Inbox reservations. */
@Repository
public class JdbcInboxRepository implements InboxRepository {

	private final JdbcTemplate jdbcTemplate;

	/** Creates the repository with the application's JDBC template. */
	public JdbcInboxRepository(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	/** {@inheritDoc} */
	@Override
	@Transactional
	public InboxReservation reserve(String consumerName, UUID eventId, String eventType,
			String envelopeFingerprint, UUID incidentId) {
		int inserted = jdbcTemplate.update("""
			INSERT INTO inbox_event
				(consumer_name, event_id, event_type, envelope_fingerprint,
				 incident_id, outcome, received_at, processed_at)
			VALUES (?, ?, ?, ?, ?, 'RESERVED', clock_timestamp(), NULL)
			ON CONFLICT (consumer_name, event_id) DO NOTHING
			""", consumerName, eventId, eventType, envelopeFingerprint, incidentId);
		if (inserted == 1) {
			return new InboxReservation(InboxReservationType.INSERTED, InboxOutcome.RESERVED,
					eventType, envelopeFingerprint, incidentId);
		}

		List<InboxReservation> winners = jdbcTemplate.query("""
			SELECT event_type, envelope_fingerprint, incident_id, outcome
			FROM inbox_event
			WHERE consumer_name = ? AND event_id = ?
			""", this::mapWinner, consumerName, eventId);
		if (winners.isEmpty()) {
			throw new IllegalStateException("Concurrent Inbox reservation is not committed yet");
		}
		InboxReservation winner = winners.get(0);
		if (!eventType.equals(winner.eventType())
				|| !envelopeFingerprint.equals(winner.envelopeFingerprint())
				|| !java.util.Objects.equals(incidentId, winner.incidentId())) {
			return new InboxReservation(InboxReservationType.CONFLICT, winner.outcome(),
					winner.eventType(), winner.envelopeFingerprint(), winner.incidentId());
		}
		return new InboxReservation(InboxReservationType.DUPLICATE, winner.outcome(),
				winner.eventType(), winner.envelopeFingerprint(), winner.incidentId());
	}

	/** {@inheritDoc} */
	@Override
	@Transactional
	public boolean complete(String consumerName, UUID eventId, InboxOutcome outcome, String lastError) {
		if (outcome == InboxOutcome.RESERVED) {
			throw new IllegalArgumentException("Only PROCESSED or SKIPPED outcomes may complete an Inbox reservation");
		}
		int updated = jdbcTemplate.update("""
			UPDATE inbox_event
			SET outcome = ?, processed_at = clock_timestamp(), last_error = ?
			WHERE consumer_name = ? AND event_id = ? AND outcome = 'RESERVED'
			""", outcome.name(), lastError, consumerName, eventId);
		return updated == 1;
	}

	private InboxReservation mapWinner(ResultSet resultSet, int rowNumber) throws SQLException {
		InboxOutcome outcome = InboxOutcome.valueOf(resultSet.getString("outcome"));
		return new InboxReservation(InboxReservationType.DUPLICATE, outcome,
				resultSet.getString("event_type"), resultSet.getString("envelope_fingerprint"),
				resultSet.getObject("incident_id", UUID.class));
	}
}
