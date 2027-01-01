package com.amltech.incidenttriage.incident.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.amltech.incidenttriage.incident.application.IncidentIntakeResult;
import com.amltech.incidenttriage.incident.application.IncidentIntakeService;
import com.amltech.incidenttriage.incident.application.IncidentRepository;
import com.amltech.incidenttriage.incident.domain.IncidentStatus;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.test.web.servlet.MockMvc;

class IncidentControllerTest {

	private MockMvc mockMvc;
	private IncidentIntakeService intakeService;
	private IncidentRepository incidentRepository;

	@BeforeEach
	void setUp() {
		intakeService = org.mockito.Mockito.mock(IncidentIntakeService.class);
		incidentRepository = org.mockito.Mockito.mock(IncidentRepository.class);
		var builder = MockMvcBuilders.standaloneSetup(
				new IncidentController(intakeService, incidentRepository));
		org.springframework.validation.beanvalidation.LocalValidatorFactoryBean validator =
				new org.springframework.validation.beanvalidation.LocalValidatorFactoryBean();
		validator.afterPropertiesSet();
		mockMvc = builder
				.addFilters(new CorrelationIdFilter())
				.setValidator(validator)
				.setControllerAdvice(new IncidentProblemHandler())
				.build();
	}

	@Test
	void acceptsIncidentAndReturnsLocationAndCorrelationHeader() throws Exception {
		UUID incidentId = UUID.randomUUID();
		when(intakeService.accept(any())).thenReturn(
				new IncidentIntakeResult(incidentId, IncidentStatus.OPEN, false,
					"Incident accepted for asynchronous triage."));

		mockMvc.perform(post("/api/v1/incidents")
				.header("Idempotency-Key", "intake-slice-1")
				.header("X-Correlation-ID", "corr-slice-1")
				.contentType("application/json")
				.content("""
					{
					  "title":"Synthetic payment latency",
					  "source":"SIMULATOR",
					  "environment":"QA",
					  "evidence":[]
					}
					"""))
				.andExpect(status().isAccepted())
				.andExpect(header().string("Location", "/api/v1/incidents/" + incidentId))
				.andExpect(header().string("X-Correlation-ID", "corr-slice-1"))
				.andExpect(jsonPath("$.incidentId").value(incidentId.toString()))
				.andExpect(jsonPath("$.status").value("OPEN"));
	}

	@Test
	void rejectsMissingIdempotencyKey() throws Exception {
		mockMvc.perform(post("/api/v1/incidents")
				.contentType("application/json")
				.content("{\"title\":\"Synthetic title\",\"source\":\"SIMULATOR\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.type").exists());
	}

	@Test
	void rejectsInvalidUUID() throws Exception {
		mockMvc.perform(get("/api/v1/incidents/not-a-uuid"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.type").exists());
	}

	@Test
	void rejectsOverlongCorrelationId() throws Exception {
		mockMvc.perform(post("/api/v1/incidents")
				.header("Idempotency-Key", "correlation-test")
				.header("X-Correlation-ID", "x".repeat(256))
				.contentType("application/json")
				.content("{\"title\":\"Synthetic title\",\"source\":\"SIMULATOR\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.title").value("Invalid correlation ID"));
	}

	@Test
	void acceptsMaximumLengthCorrelationId() throws Exception {
		String correlationId = "x".repeat(255);
		when(intakeService.accept(any())).thenReturn(
				IncidentIntakeResult.accepted(UUID.randomUUID(), false));
		mockMvc.perform(post("/api/v1/incidents")
				.header("Idempotency-Key", "correlation-max-length")
				.header("X-Correlation-ID", correlationId)
				.contentType("application/json")
				.content("{\"title\":\"Synthetic title\",\"source\":\"SIMULATOR\"}"))
				.andExpect(status().isAccepted())
				.andExpect(header().string("X-Correlation-ID", correlationId));
	}

	@Test
	void rejectsControlCharactersBeforeTrimmingCorrelationId() throws Exception {
		for (String correlationId : java.util.List.of((char) 1 + "corr", "corr" + (char) 1, "\t")) {
			mockMvc.perform(post("/api/v1/incidents")
					.header("Idempotency-Key", "correlation-control")
					.header("X-Correlation-ID", correlationId)
					.contentType("application/json")
					.content("{\"title\":\"Synthetic title\",\"source\":\"SIMULATOR\"}"))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.title").value("Invalid correlation ID"));
		}
	}

	@Test
	void rejectsOversizedPage() throws Exception {
		mockMvc.perform(get("/api/v1/incidents?page=0&size=101"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.type").exists());
	}

	@Test
	void rejectsInvalidDetectedTimeRange() throws Exception {
		mockMvc.perform(get("/api/v1/incidents")
				.param("detectedAtFrom", "2026-12-30T11:00:00Z")
				.param("detectedAtTo", "2026-12-30T10:00:00Z"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.type").exists());
	}
}
