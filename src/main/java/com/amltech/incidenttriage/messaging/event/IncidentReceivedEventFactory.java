package com.amltech.incidenttriage.messaging.event;

import com.amltech.incidenttriage.incident.application.IncidentIntakeCommand;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/** Creates and serializes incident.received event envelopes. */
@Component
public class IncidentReceivedEventFactory {

	private final ObjectMapper objectMapper;

	/** Creates an incident.received event factory using Spring's Jackson serializer. */
	public IncidentReceivedEventFactory(ObjectMapper objectMapper) {
		this.objectMapper = objectMapper;
	}

	/** Creates and serializes one incident.received envelope. */
	public String create(
			UUID eventId,
			Instant occurredAt,
			IncidentIntakeCommand command,
			UUID incidentId,
			List<UUID> evidenceReferenceIds
	) {
		String environment = command.environment() == null ? "UNKNOWN" : command.environment().name();
		IncidentReceivedPayload payload = new IncidentReceivedPayload(
				incidentId,
				command.source().name(),
				environment,
				command.applicationName(),
				command.affectedService(),
				command.detectedAt(),
				evidenceReferenceIds
		);

		EventEnvelope<IncidentReceivedPayload> envelope = new EventEnvelope<>(
				eventId,
				"incident.received",
				1,
				occurredAt,
				"incident-api",
				"Incident",
				incidentId,
				command.correlationId(),
				null,
				payload
		);

		validateCrossFields(envelope);
		String json = objectMapper.writeValueAsString(envelope);
		ObjectNode root = (ObjectNode) objectMapper.readTree(json);
		ObjectNode payloadNode = (ObjectNode) root.get("payload");
		if (payload.applicationName() == null) {
			payloadNode.remove("applicationName");
		}
		if (payload.affectedService() == null) {
			payloadNode.remove("affectedService");
		}
		if (payload.detectedAt() == null) {
			payloadNode.remove("detectedAt");
		}
		return objectMapper.writeValueAsString(root);
	}

	private void validateCrossFields(EventEnvelope<IncidentReceivedPayload> envelope) {
		if (!"incident.received".equals(envelope.eventType()) || envelope.eventVersion() != 1) {
			throw new IllegalArgumentException("Invalid incident.received event metadata");
		}
		if (!envelope.aggregateId().equals(envelope.payload().incidentId())) {
			throw new IllegalArgumentException("aggregateId must equal payload incidentId");
		}
		if (envelope.causationId() != null) {
			throw new IllegalArgumentException("incident.received causationId must be null");
		}
	}
}
