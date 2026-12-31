package com.amltech.incidenttriage.incident.api;

import com.amltech.incidenttriage.incident.application.IncidentIntakeResult;
import com.amltech.incidenttriage.incident.application.IncidentIntakeService;
import com.amltech.incidenttriage.incident.application.IncidentRepository;
import com.amltech.incidenttriage.incident.domain.Environment;
import com.amltech.incidenttriage.incident.domain.IncidentSource;
import com.amltech.incidenttriage.incident.domain.IncidentStatus;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** REST endpoints for incident intake and read-only incident retrieval. */
@RestController
@RequestMapping("/api/v1/incidents")
@Validated
public class IncidentController {

	private static final int DEFAULT_PAGE_SIZE = 20;
	private static final int MAX_PAGE_SIZE = 100;

	private final IncidentIntakeService intakeService;
	private final IncidentRepository incidentRepository;

	/** Creates the incident controller with intake and read repositories. */
	public IncidentController(IncidentIntakeService intakeService, IncidentRepository incidentRepository) {
		this.intakeService = intakeService;
		this.incidentRepository = incidentRepository;
	}

	/** Accepts a synthetic or source incident for durable asynchronous intake. */
	@PostMapping
	public ResponseEntity<IncidentAcceptedResponse> create(
			@RequestHeader("Idempotency-Key") @Size(min = 1, max = 255) String idempotencyKey,
			@Valid @RequestBody IncidentIntakeRequest request,
			HttpServletRequest servletRequest
	) {
		String correlationId = (String) servletRequest.getAttribute(CorrelationIdFilter.HEADER);
		IncidentIntakeResult result = intakeService.accept(
				IncidentApiMapper.toCommand(request, idempotencyKey, correlationId));
		IncidentAcceptedResponse response = new IncidentAcceptedResponse(
				result.incidentId(), result.status(), result.message());
		return ResponseEntity.accepted()
				.header(CorrelationIdFilter.HEADER, correlationId)
				.location(URI.create("/api/v1/incidents/" + result.incidentId()))
				.body(response);
	}

	/** Retrieves one persisted incident by UUID. */
	@GetMapping("/{incidentId}")
	public ResponseEntity<IncidentResponse> getById(@PathVariable UUID incidentId,
			HttpServletRequest servletRequest) {
		return incidentRepository.findById(incidentId)
				.map(IncidentApiMapper::toResponse)
				.map(ResponseEntity::ok)
				.orElseThrow(() -> new IncidentNotFoundException(incidentId));
	}

	/** Lists incidents with bounded pagination and optional filters. */
	@GetMapping
	public IncidentPageResponse search(
			@RequestParam(required = false) IncidentStatus status,
			@RequestParam(required = false) IncidentSource source,
			@RequestParam(required = false) Environment environment,
			@RequestParam(required = false) Instant detectedAtFrom,
			@RequestParam(required = false) Instant detectedAtTo,
			@RequestParam(defaultValue = "0") @Min(0) int page,
			@RequestParam(required = false) @Min(1) @Max(MAX_PAGE_SIZE) Integer size
	) {
		if (detectedAtFrom != null && detectedAtTo != null && detectedAtFrom.isAfter(detectedAtTo)) {
			throw new IllegalArgumentException("detectedAtFrom must not be after detectedAtTo");
		}
		if (size != null && (size < 1 || size > MAX_PAGE_SIZE)) {
			throw new IllegalArgumentException("size must be between 1 and " + MAX_PAGE_SIZE);
		}
		int effectiveSize = size == null ? DEFAULT_PAGE_SIZE : size;
		PageRequest pageRequest = PageRequest.of(page, effectiveSize,
				Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id")));
		var result = incidentRepository.search(status, source, environment,
				detectedAtFrom, detectedAtTo, pageRequest);
		return new IncidentPageResponse(
				result.getContent().stream().map(IncidentApiMapper::toResponse).toList(),
				result.getNumber(), result.getSize(), result.getTotalElements(),
				result.getTotalPages(), "createdAt,DESC;id,ASC"
		);
	}
}
