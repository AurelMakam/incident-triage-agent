package com.amltech.incidenttriage.incident.application;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.amltech.incidenttriage.incident.domain.Environment;
import com.amltech.incidenttriage.incident.domain.IncidentSource;
import com.amltech.incidenttriage.messaging.event.IncidentReceivedEventFactory;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import tools.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.Test;

class IncidentReceivedEventSchemaValidatorTest {

	private final IncidentReceivedEventSchemaValidator validator =
			new IncidentReceivedEventSchemaValidator(new ObjectMapper());

	@Test
	void validSampleEventPasses() {
		assertDoesNotThrow(() -> validator.validate(validEvent()));
	}

	@Test
	void invalidVersionFails() {
		String event = validEvent().replace("\"eventVersion\":1", "\"eventVersion\":2");
		assertThrows(IllegalArgumentException.class, () -> validator.validate(event));
	}

	@Test
	void invalidEventTypeFails() {
		String event = validEvent().replace("\"incident.received\"", "\"incident.other\"");
		assertThrows(IllegalArgumentException.class, () -> validator.validate(event));
	}

	@Test
	void invalidAggregateTypeFails() {
		String event = validEvent().replace("\"aggregateType\":\"Incident\"", "\"aggregateType\":\"Other\"");
		assertThrows(IllegalArgumentException.class, () -> validator.validate(event));
	}

	@Test
	void malformedTimestampFailsFormatValidation() {
		String event = validEvent().replace("2026-12-30T10:00:00Z", "not-a-timestamp");
		assertThrows(IllegalArgumentException.class, () -> validator.validate(event));
	}

	@Test
	void missingRequiredFieldFails() {
		String event = validEvent().replace("  \"correlationId\":\"corr-1\",\n", "");
		assertThrows(IllegalArgumentException.class, () -> validator.validate(event));
	}

	@Test
	void duplicateEvidenceIdsFail() {
		String duplicateId = "e9a8c2e1-7c5c-4b5f-aea5-38e77e1c8d51";
		String event = validEvent().replace(
				"[\"e9a8c2e1-7c5c-4b5f-aea5-38e77e1c8d51\"]",
				"[\"" + duplicateId + "\",\"" + duplicateId + "\"]");
		assertThrows(IllegalArgumentException.class, () -> validator.validate(event));
	}

	@Test
	void currentlyAcceptsEvidenceIdCaseVariants() {
		String event = validEvent().replace(
				"[\"e9a8c2e1-7c5c-4b5f-aea5-38e77e1c8d51\"]",
				"[\"e9a8c2e1-7c5c-4b5f-aea5-38e77e1c8d51\",\"E9A8C2E1-7C5C-4B5F-AEA5-38E77E1C8D51\"]");
		assertDoesNotThrow(() -> validator.validate(event));
	}

	@Test
	void currentlyAcceptsNonUuidCausationString() {
		String event = validEvent().replace("\"causationId\":null", "\"causationId\":\"not-a-uuid\"");
		assertDoesNotThrow(() -> validator.validate(event));
	}

	@Test
	void typedFactoryOutputPassesSchema() {
		UUID incidentId = UUID.fromString("c4e31d55-02aa-4a12-b5b8-2b1b12b7d021");
		UUID evidenceId = UUID.fromString("e9a8c2e1-7c5c-4b5f-aea5-38e77e1c8d51");
		IncidentIntakeCommand command = new IncidentIntakeCommand(
				"typed-schema-test", "corr-typed", null, "Synthetic title", null,
				IncidentSource.SIMULATOR, null, null, Environment.QA, null, List.of());
		IncidentReceivedEventFactory factory = new IncidentReceivedEventFactory(new ObjectMapper());
		String json = factory.create(
				UUID.fromString("b3e12d9a-32e0-4e32-8d32-6e1a6f0f0a01"),
				Instant.parse("2026-12-31T10:00:00Z"), command, incidentId, List.of(evidenceId));

		assertDoesNotThrow(() -> validator.validate(json));
	}

	@Test
	void malformedUuidFailsFormatValidation() {
		String event = validEvent().replace("b3e12d9a-32e0-4e32-8d32-6e1a6f0f0a01", "not-a-uuid");
		assertThrows(IllegalArgumentException.class, () -> validator.validate(event));
	}

	@Test
	void mismatchedAggregateAndIncidentIdsFail() {
		String event = validEvent().replace(
				"\"incidentId\":\"c4e31d55-02aa-4a12-b5b8-2b1b12b7d021\"",
				"\"incidentId\":\"1b341d55-02aa-4a12-b5b8-2b1b12b7d021\"");
		assertThrows(IllegalArgumentException.class, () -> validator.validate(event));
	}

	private String validEvent() {
		return """
			{
			  "eventId":"b3e12d9a-32e0-4e32-8d32-6e1a6f0f0a01",
			  "eventType":"incident.received",
			  "eventVersion":1,
			  "occurredAt":"2026-12-30T10:00:00Z",
			  "producer":"incident-api",
			  "aggregateType":"Incident",
			  "aggregateId":"c4e31d55-02aa-4a12-b5b8-2b1b12b7d021",
			  "correlationId":"corr-1",
			  "causationId":null,
			  "payload":{
			    "incidentId":"c4e31d55-02aa-4a12-b5b8-2b1b12b7d021",
			    "source":"SIMULATOR",
			    "environment":"QA",
			    "applicationName":"payments-api",
			    "affectedService":"payment-processing",
			    "detectedAt":"2026-12-30T09:59:00Z",
			    "evidenceReferenceIds":["e9a8c2e1-7c5c-4b5f-aea5-38e77e1c8d51"]
			  }
			}
			""";
	}
}
