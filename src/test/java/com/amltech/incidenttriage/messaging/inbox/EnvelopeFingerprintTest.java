package com.amltech.incidenttriage.messaging.inbox;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class EnvelopeFingerprintTest {

	private final ObjectMapper objectMapper = new ObjectMapper();

	@Test
	void materialPayloadChangeChangesFingerprint() {
		String first = "{\"eventId\":\"a\",\"payload\":{\"incidentId\":\"b\"}}";
		String second = "{\"eventId\":\"a\",\"payload\":{\"incidentId\":\"c\"}}";
		assertNotEquals(EnvelopeFingerprint.sha256(objectMapper, first),
				EnvelopeFingerprint.sha256(objectMapper, second));
	}

	@Test
	void propertyOrderAndWhitespaceDoNotChangeFingerprint() {
		String first = "{ \"eventId\":\"a\", \"payload\":{\"incidentId\":\"b\"} }";
		String second = "{\"payload\":{\"incidentId\":\"b\"},\"eventId\":\"a\"}";
		assertEquals(EnvelopeFingerprint.sha256(objectMapper, first),
				EnvelopeFingerprint.sha256(objectMapper, second));
	}
}
