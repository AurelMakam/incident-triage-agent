package com.amltech.incidenttriage;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.SpringBootApplication;

class IncidentTriageAgentApplicationTests {

	@Test
	void bootstrapClassIsConfiguredWithoutStartingDatabaseInfrastructure() throws NoSuchMethodException {
		assertNotNull(IncidentTriageAgentApplication.class.getDeclaredMethod("main", String[].class));
		assertTrue(IncidentTriageAgentApplication.class.isAnnotationPresent(SpringBootApplication.class));
		assertTrue(IncidentTriageAgentApplication.class.getPackageName().startsWith("com.amltech.incidenttriage"));
	}

}