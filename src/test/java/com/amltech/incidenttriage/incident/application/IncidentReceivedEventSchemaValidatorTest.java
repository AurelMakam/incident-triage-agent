package com.amltech.incidenttriage.incident.application;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class IncidentReceivedEventSchemaValidatorTest {

	private final IncidentReceivedEventSchemaValidator validator =
			new IncidentReceivedEventSchemaValidator();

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
	void missingRequiredFieldFails() {
		String event = validEvent().replace("  \"correlationId\":\"corr-1\",\n", "");
		assertThrows(IllegalArgumentException.class, () -> validator.validate(event));
	}

	@Test
	void malformedUuidFailsFormatValidation() {
		String event = validEvent().replace("b3e12d9a-32e0-4e32-8d32-6e1a6f0f0a01", "not-a-uuid");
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
