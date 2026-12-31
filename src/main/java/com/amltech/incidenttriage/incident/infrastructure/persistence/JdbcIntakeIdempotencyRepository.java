package com.amltech.incidenttriage.incident.infrastructure.persistence;

import com.amltech.incidenttriage.incident.application.IntakeIdempotencyRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** JDBC implementation of scoped incident-intake idempotency. */
@Repository
public class JdbcIntakeIdempotencyRepository implements IntakeIdempotencyRepository {

	private final JdbcTemplate jdbcTemplate;

	/** Creates the repository with the application's JDBC template. */
	public JdbcIntakeIdempotencyRepository(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	/** {@inheritDoc} */
	@Override
	public boolean tryInsert(String scope, String idempotencyKey, String fingerprint,
			UUID incidentId, UUID eventId) {
		int inserted = jdbcTemplate.update("""
			INSERT INTO intake_idempotency_record
				(scope, idempotency_key, request_fingerprint, incident_id, event_id)
			VALUES (?, ?, ?, ?, ?)
			ON CONFLICT (scope, idempotency_key) DO NOTHING
			""", scope, idempotencyKey, fingerprint, incidentId, eventId);
		return inserted == 1;
	}

	/** {@inheritDoc} */
	@Override
	public Optional<IntakeIdempotencyRecord> find(String scope, String idempotencyKey) {
		List<IntakeIdempotencyRecord> records = jdbcTemplate.query("""
			SELECT request_fingerprint, incident_id, event_id
			FROM intake_idempotency_record
			WHERE scope = ? AND idempotency_key = ?
				AND incident_id IS NOT NULL AND event_id IS NOT NULL
			""", this::mapRecord, scope, idempotencyKey);
		return records.stream().findFirst();
	}

	private IntakeIdempotencyRecord mapRecord(ResultSet resultSet, int rowNumber) throws SQLException {
		UUID incidentId = resultSet.getObject("incident_id", UUID.class);
		UUID eventId = resultSet.getObject("event_id", UUID.class);
		if (incidentId == null || eventId == null) {
			return null;
		}
		return new IntakeIdempotencyRecord(
				resultSet.getString("request_fingerprint"), incidentId, eventId);
	}
}
