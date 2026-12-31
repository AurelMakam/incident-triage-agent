package com.amltech.incidenttriage.incident.application;

import com.amltech.incidenttriage.incident.domain.ClassificationProvenance;
import com.amltech.incidenttriage.incident.domain.EvidenceReference;
import com.amltech.incidenttriage.incident.domain.Incident;
import com.amltech.incidenttriage.incident.domain.IncidentCategory;
import com.amltech.incidenttriage.incident.domain.IncidentPriority;
import com.amltech.incidenttriage.incident.domain.IncidentSeverity;
import com.amltech.incidenttriage.messaging.outbox.OutboxRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Transactional incident intake application service. */
@Service
public class IncidentIntakeService {

	private static final String INTAKE_SCOPE = "LOCAL";
	private static final String EVENT_TYPE = "incident.received";

	private final IncidentRepository incidentRepository;
	private final IntakeIdempotencyRepository idempotencyRepository;
	private final OutboxRepository outboxRepository;
	private final IncidentReceivedEventSchemaValidator eventSchemaValidator;
	private final Clock clock;

	/** Creates the intake service and injects persistence, outbox, schema, and clock dependencies. */
	public IncidentIntakeService(
			IncidentRepository incidentRepository,
			IntakeIdempotencyRepository idempotencyRepository,
			OutboxRepository outboxRepository,
			IncidentReceivedEventSchemaValidator eventSchemaValidator,
			Clock clock
	) {
		this.incidentRepository = incidentRepository;
		this.idempotencyRepository = idempotencyRepository;
		this.outboxRepository = outboxRepository;
		this.eventSchemaValidator = eventSchemaValidator;
		this.clock = clock;
	}

	/**
	 * Atomically accepts an incident, evidence, idempotency record, and initial outbox row.
	 *
	 * @param command caller-supplied intake command
	 * @return accepted incident result or replay result
	 * @throws IntakeIdempotencyConflictException if the key has a different fingerprint
	 */
	@Transactional
	public IncidentIntakeResult accept(IncidentIntakeCommand command) {
		String fingerprint = IncidentIntakeCanonicalizer.fingerprint(command);

		UUID incidentId = UUID.randomUUID();
		UUID eventId = UUID.randomUUID();
		Instant occurredAt = Instant.now(clock);
		Instant createdAt = occurredAt;

		List<UUID> evidenceIds = new ArrayList<>();
		Incident incident = Incident.create(
				incidentId,
				command.externalReference(),
				command.title(),
				command.description(),
				command.source(),
				command.applicationName(),
				command.affectedService(),
				command.environment(),
				IncidentCategory.UNKNOWN,
				IncidentSeverity.UNKNOWN,
				IncidentPriority.UNKNOWN,
				ClassificationProvenance.UNSPECIFIED,
				ClassificationProvenance.UNSPECIFIED,
				ClassificationProvenance.UNSPECIFIED,
				command.detectedAt(),
				createdAt,
				null,
				command.correlationId()
		);

		for (IncidentIntakeCommand.EvidenceCommand evidenceCommand : command.evidence()) {
			UUID evidenceId = UUID.randomUUID();
			evidenceIds.add(evidenceId);
			incident.addEvidenceReference(EvidenceReference.create(
					evidenceId,
					incidentId,
					evidenceCommand.type(),
					evidenceCommand.sourceSystem(),
					evidenceCommand.resourceReference(),
					evidenceCommand.description(),
					evidenceCommand.observedAt(),
					evidenceCommand.contentHash(),
					createdAt
			), createdAt);
		}

		String eventJson = createIncidentReceivedEnvelope(
				eventId, occurredAt, command, incidentId, evidenceIds);
		eventSchemaValidator.validate(eventJson);
		validateEnvelopeCrossFields(eventId, incidentId, command.correlationId(), eventJson);

		if (!idempotencyRepository.tryInsert(INTAKE_SCOPE, command.idempotencyKey(), fingerprint,
				incidentId, eventId)) {
			var existing = idempotencyRepository.find(INTAKE_SCOPE, command.idempotencyKey());
			if (existing.isEmpty()) {
				throw new IllegalStateException("Concurrent idempotency record is not committed yet");
			}
			if (!fingerprint.equals(existing.get().fingerprint())) {
				throw new IntakeIdempotencyConflictException(command.idempotencyKey());
			}
			Incident persistedIncident = incidentRepository.findById(existing.get().incidentId()).orElseThrow(
					() -> new IllegalStateException("Idempotency record references missing incident"));
			return IncidentIntakeResult.accepted(persistedIncident.id(), persistedIncident.status(), true);
		}

		Incident savedIncident = incidentRepository.save(incident);
		outboxRepository.insert(
				eventId,
				"Incident",
				savedIncident.id(),
				EVENT_TYPE,
				eventJson,
				occurredAt
		);

		return IncidentIntakeResult.accepted(savedIncident.id(), false);
	}

	private String createIncidentReceivedEnvelope(
			UUID eventId,
			Instant occurredAt,
			IncidentIntakeCommand command,
			UUID incidentId,
			List<UUID> evidenceIds
	) {
		Map<String, Object> payload = new LinkedHashMap<>();
		payload.put("incidentId", incidentId.toString());
		payload.put("source", command.source().name());
		payload.put("environment", command.environment() == null ? "UNKNOWN" : command.environment().name());
		if (command.applicationName() != null) {
			payload.put("applicationName", command.applicationName());
		}
		if (command.affectedService() != null) {
			payload.put("affectedService", command.affectedService());
		}
		if (command.detectedAt() != null) {
			payload.put("detectedAt", command.detectedAt().toString());
		}
		payload.put("evidenceReferenceIds", evidenceIds.stream().map(UUID::toString).toList());

		Map<String, Object> envelope = new LinkedHashMap<>();
		envelope.put("eventId", eventId.toString());
		envelope.put("eventType", EVENT_TYPE);
		envelope.put("eventVersion", 1);
		envelope.put("occurredAt", occurredAt.toString());
		envelope.put("producer", "incident-api");
		envelope.put("aggregateType", "Incident");
		envelope.put("aggregateId", incidentId.toString());
		envelope.put("correlationId", command.correlationId());
		envelope.put("causationId", null);
		envelope.put("payload", payload);

		return toJson(envelope);
	}

	private void validateEnvelopeCrossFields(UUID eventId, UUID incidentId,
			String correlationId, String eventJson) {
		if (eventId == null || incidentId == null || correlationId == null || correlationId.isBlank()) {
			throw new IllegalArgumentException("Event envelope cross-field values are invalid");
		}
		String aggregateMarker = "\"aggregateId\":\"" + incidentId + "\"";
		if (!eventJson.contains(aggregateMarker)) {
			throw new IllegalArgumentException("aggregateId must equal incidentId");
		}
		String incidentMarker = "\"incidentId\":\"" + incidentId + "\"";
		if (!eventJson.contains(incidentMarker)) {
			throw new IllegalArgumentException("payload incidentId must equal aggregateId");
		}
	}

	private String toJson(Map<String, Object> object) {
		StringBuilder json = new StringBuilder("{");
		appendMapEntries(json, object);
		return json.append('}').toString();
	}

	private void appendMapEntries(StringBuilder json, Map<String, Object> object) {
		boolean first = true;
		for (Map.Entry<String, Object> entry : object.entrySet()) {
			if (!first) {
				json.append(',');
			}
			first = false;
			json.append('"').append(escape(entry.getKey())).append("\":");
			appendJsonValue(json, entry.getValue());
		}
	}

	@SuppressWarnings("unchecked")
	private void appendJsonValue(StringBuilder json, Object value) {
		if (value == null) {
			json.append("null");
		} else if (value instanceof String string) {
			json.append('"').append(escape(string)).append('"');
		} else if (value instanceof Number number) {
			json.append(number);
		} else if (value instanceof Map<?, ?> map) {
			json.append('{');
			appendMapEntries(json, (Map<String, Object>) map);
			json.append('}');
		} else if (value instanceof List<?> list) {
			json.append('[');
			for (int index = 0; index < list.size(); index++) {
				if (index > 0) {
					json.append(',');
				}
				appendJsonValue(json, list.get(index));
			}
			json.append(']');
		} else {
			throw new IllegalArgumentException("Unsupported event JSON value: " + value.getClass());
		}
	}

	private String escape(String value) {
		return value
				.replace("\\", "\\\\")
				.replace("\"", "\\\"")
				.replace("\n", "\\n")
				.replace("\r", "\\r")
				.replace("\t", "\\t");
	}
}
