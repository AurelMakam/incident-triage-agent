package com.amltech.incidenttriage.messaging.event;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.amltech.incidenttriage.incident.application.IncidentIntakeCommand;
import com.amltech.incidenttriage.incident.application.IncidentReceivedEventSchemaValidator;
import com.amltech.incidenttriage.incident.domain.Environment;
import com.amltech.incidenttriage.incident.domain.IncidentSource;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class IncidentReceivedEventFactoryTest {

	@Test
	void serializesTypedEnvelopeWithAggregateMatchingPayload() {
		UUID incidentId = UUID.fromString("c4e31d55-02aa-4a12-b5b8-2b1b12b7d021");
		UUID evidenceId = UUID.fromString("e9a8c2e1-7c5c-4b5f-aea5-38e77e1c8d51");
		IncidentIntakeCommand command = new IncidentIntakeCommand(
				"typed-event-test", "corr-typed", null, "Synthetic title", null,
				IncidentSource.SIMULATOR, null, null, Environment.QA, null, List.of());

		IncidentReceivedEventFactory factory = new IncidentReceivedEventFactory(new ObjectMapper());
		String json = factory.create(
				UUID.fromString("b3e12d9a-32e0-4e32-8d32-6e1a6f0f0a01"),
				Instant.parse("2026-12-31T10:00:00Z"), command, incidentId, List.of(evidenceId));

		assertTrue(json.contains("\"aggregateId\":\"" + incidentId + "\""));
		assertTrue(json.contains("\"incidentId\":\"" + incidentId + "\""));
		assertTrue(!json.contains("\"applicationName\":null"));
		assertTrue(!json.contains("\"detectedAt\":null"));
		new IncidentReceivedEventSchemaValidator().validate(json);
	}
}
