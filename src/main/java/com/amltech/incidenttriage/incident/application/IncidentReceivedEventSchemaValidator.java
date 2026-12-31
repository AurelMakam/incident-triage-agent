package com.amltech.incidenttriage.incident.application;

import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/** Validates incident.received outbox payload envelopes against the bundled Draft 2020-12 schema. */
@Component
public class IncidentReceivedEventSchemaValidator {

	private final Schema schema;
	private final ObjectMapper objectMapper;

	/** Loads the versioned event schema and enables Draft 2020-12 format assertions. */
	public IncidentReceivedEventSchemaValidator(ObjectMapper objectMapper) {
		this.objectMapper = objectMapper;
		try {
			ClassPathResource resource = new ClassPathResource("schemas/incident.received.v1.schema.json");
			String schemaJson = resource.getContentAsString(StandardCharsets.UTF_8);
			SchemaRegistry registry = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12);
			schema = registry.getSchema(schemaJson, InputFormat.JSON);
		} catch (IOException exception) {
			throw new IllegalStateException("Unable to load incident.received.v1 JSON Schema", exception);
		}
	}

	/**
	 * Validates an event envelope and throws when any assertion or format fails.
	 *
	 * @param eventJson serialized event envelope
	 */
	public void validate(String eventJson) {
		var errors = schema.validate(eventJson, InputFormat.JSON,
				executionContext -> executionContext.executionConfig(
						executionConfig -> executionConfig.formatAssertionsEnabled(true)));
		if (!errors.isEmpty()) {
			throw new IllegalArgumentException("incident.received.v1 JSON Schema validation failed: "
					+ errors.stream().map(Object::toString).toList());
		}
		var envelope = objectMapper.readTree(eventJson);
		UUID aggregateId = UUID.fromString(envelope.get("aggregateId").asString());
		UUID incidentId = UUID.fromString(envelope.get("payload").get("incidentId").asString());
		if (!aggregateId.equals(incidentId)) {
			throw new IllegalArgumentException("aggregateId must equal payload incidentId");
		}
	}
}
