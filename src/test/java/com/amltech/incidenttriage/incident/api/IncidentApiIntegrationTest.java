package com.amltech.incidenttriage.incident.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class IncidentApiIntegrationTest {

	@Container
	static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.7")
			.withDatabaseName("incident_triage")
			.withUsername("test")
			.withPassword("test");

	@DynamicPropertySource
	static void configureDatabase(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", postgres::getJdbcUrl);
		registry.add("spring.datasource.username", postgres::getUsername);
		registry.add("spring.datasource.password", postgres::getPassword);
	}

	@Autowired
	private WebApplicationContext webApplicationContext;

	private MockMvc mockMvc;

	@Autowired
	private Flyway flyway;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@BeforeEach
	void cleanDatabase() {
		mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
				.addFilters(new CorrelationIdFilter())
				.build();
		flyway.migrate();
		jdbcTemplate.update("delete from outbox_event");
		jdbcTemplate.update("delete from intake_idempotency_record");
		jdbcTemplate.update("delete from evidence_reference");
		jdbcTemplate.update("delete from incident");
	}

	@Test
	void postReturnsAcceptedAndReplayReturnsOriginalIncident() throws Exception {
		String body = """
			{
			  "title":"Synthetic API latency",
			  "source":"SIMULATOR",
			  "environment":"QA",
			  "evidence":[{
			    "type":"METRICS",
			    "sourceSystem":"synthetic-monitor",
			    "resourceReference":"metric-api-1"
			  }]
			}
			""";

		var first = mockMvc.perform(post("/api/v1/incidents")
				.header("Idempotency-Key", "api-intake-1")
				.header("X-Correlation-ID", "corr-api-1")
				.contentType("application/json")
				.content(body))
				.andReturn();
		assertEquals(202, first.getResponse().getStatus(),
				"POST response body: " + first.getResponse().getContentAsString());
		assertEquals("OPEN", com.jayway.jsonpath.JsonPath.read(
				first.getResponse().getContentAsString(), "$.status"));
		String incidentId = com.jayway.jsonpath.JsonPath.read(
				first.getResponse().getContentAsString(), "$.incidentId");
		assertEquals("/api/v1/incidents/" + incidentId,
				first.getResponse().getHeader("Location"));

		jdbcTemplate.update("update incident set status = 'TRIAGING' where id = ?::uuid", incidentId);
		mockMvc.perform(get("/api/v1/incidents/{incidentId}", incidentId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("TRIAGING"));

		var replay = mockMvc.perform(post("/api/v1/incidents")
				.header("Idempotency-Key", "api-intake-1")
				.header("X-Correlation-ID", "corr-api-retry")
				.contentType("application/json")
				.content(body))
				.andExpect(status().isAccepted())
				.andExpect(header().string("X-Correlation-ID", "corr-api-retry"))
				.andExpect(header().string("Location", "/api/v1/incidents/" + incidentId))
				.andExpect(jsonPath("$.incidentId").value(incidentId))
				.andExpect(jsonPath("$.status").value("OPEN"))
				.andReturn();
		assertEquals(first.getResponse().getContentAsString(), replay.getResponse().getContentAsString());

		org.junit.jupiter.api.Assertions.assertEquals(1,
				jdbcTemplate.queryForObject("select count(*) from incident", Integer.class));
		org.junit.jupiter.api.Assertions.assertEquals(1,
				jdbcTemplate.queryForObject("select count(*) from evidence_reference", Integer.class));
		org.junit.jupiter.api.Assertions.assertEquals(1,
				jdbcTemplate.queryForObject("select count(*) from outbox_event", Integer.class));
	}

	@Test
	void getByIdAndPaginationWork() throws Exception {
		String body = """
			{"title":"Synthetic list incident","source":"SIMULATOR","environment":"QA"}
			""";
		var accepted = mockMvc.perform(post("/api/v1/incidents")
				.header("Idempotency-Key", "api-list-1")
				.contentType("application/json")
				.content(body))
				.andExpect(status().isAccepted())
				.andReturn();
		String incidentId = com.jayway.jsonpath.JsonPath.read(
				accepted.getResponse().getContentAsString(), "$.incidentId");

		mockMvc.perform(get("/api/v1/incidents/{incidentId}", incidentId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.incidentId").value(incidentId))
				.andExpect(jsonPath("$.status").value("OPEN"));

		mockMvc.perform(get("/api/v1/incidents")
				.param("status", "OPEN")
				.param("source", "SIMULATOR")
				.param("environment", "QA")
				.param("page", "0")
				.param("size", "20"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.size").value(20))
				.andExpect(jsonPath("$.sort").value("createdAt,DESC;id,ASC"));
	}

	@Test
	void duplicateExternalReferenceReturnsConflict() throws Exception {
		String body = "{\"externalReference\":\"SIM-DUPLICATE-API\",\"title\":\"First synthetic incident\",\"source\":\"SIMULATOR\"}";
		mockMvc.perform(post("/api/v1/incidents")
				.header("Idempotency-Key", "api-duplicate-ref-1")
				.contentType("application/json")
				.content(body))
				.andExpect(status().isAccepted());

		mockMvc.perform(post("/api/v1/incidents")
				.header("Idempotency-Key", "api-duplicate-ref-2")
				.contentType("application/json")
				.content(body))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.title").value("Duplicate incident record"));
	}

	@Test
	void unknownIncidentReturnsNotFound() throws Exception {
		mockMvc.perform(get("/api/v1/incidents/{incidentId}", java.util.UUID.randomUUID()))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.title").value("Incident not found"));
	}

	@Test
	void changedBodyReturnsConflict() throws Exception {
		String body = "{\"title\":\"Original synthetic title\",\"source\":\"SIMULATOR\"}";
		mockMvc.perform(post("/api/v1/incidents")
				.header("Idempotency-Key", "api-conflict-1")
				.contentType("application/json")
				.content(body))
				.andExpect(status().isAccepted());

		String changed = "{\"title\":\"Changed synthetic title\",\"source\":\"SIMULATOR\"}";
		mockMvc.perform(post("/api/v1/incidents")
				.header("Idempotency-Key", "api-conflict-1")
				.contentType("application/json")
				.content(changed))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.title").value("Idempotency conflict"));
	}
}
