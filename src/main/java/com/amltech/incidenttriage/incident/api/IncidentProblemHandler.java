package com.amltech.incidenttriage.incident.api;

import com.amltech.incidenttriage.incident.application.IntakeIdempotencyConflictException;
import jakarta.validation.ConstraintViolationException;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** Centralized safe Problem Details responses for the incident API. */
@RestControllerAdvice
public class IncidentProblemHandler {

	@ExceptionHandler(IncidentNotFoundException.class)
	public ProblemDetail handleNotFound(IncidentNotFoundException exception) {
		ProblemDetail detail = ProblemDetail.forStatusAndDetail(
				HttpStatus.NOT_FOUND, "Incident was not found");
		detail.setType(URI.create("urn:incident-triage:problem:incident-not-found"));
		detail.setTitle("Incident not found");
		return detail;
	}

	@ExceptionHandler(IntakeIdempotencyConflictException.class)
	public ProblemDetail handleIdempotencyConflict(IntakeIdempotencyConflictException exception) {
		ProblemDetail detail = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT, "Idempotency key was reused with a different request body");
		detail.setType(URI.create("urn:incident-triage:problem:idempotency-conflict"));
		detail.setTitle("Idempotency conflict");
		return detail;
	}

	@ExceptionHandler(DataIntegrityViolationException.class)
	public ProblemDetail handleDuplicateExternalReference(DataIntegrityViolationException exception) {
		ProblemDetail detail = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT, "The incident conflicts with an existing record");
		detail.setType(URI.create("urn:incident-triage:problem:duplicate-record"));
		detail.setTitle("Duplicate incident record");
		return detail;
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ProblemDetail handleBeanValidation(MethodArgumentNotValidException exception) {
		Map<String, String> violations = new LinkedHashMap<>();
		exception.getBindingResult().getFieldErrors().forEach(error ->
				violations.put(error.getField(), error.getDefaultMessage()));
		ProblemDetail detail = ProblemDetail.forStatusAndDetail(
				HttpStatus.BAD_REQUEST, "One or more request fields are invalid");
		detail.setType(URI.create("urn:incident-triage:problem:validation"));
		detail.setTitle("Validation failed");
		detail.setProperty("errors", violations);
		return detail;
	}

	@ExceptionHandler(IllegalArgumentException.class)
	public ProblemDetail handleIllegalArgument(IllegalArgumentException exception) {
		ProblemDetail detail = ProblemDetail.forStatusAndDetail(
				HttpStatus.BAD_REQUEST, exception.getMessage());
		detail.setType(URI.create("urn:incident-triage:problem:invalid-request"));
		detail.setTitle("Invalid request");
		return detail;
	}

	@ExceptionHandler({ConstraintViolationException.class, MethodArgumentTypeMismatchException.class,
			HttpMessageNotReadableException.class,
			MissingRequestHeaderException.class})
	public ProblemDetail handleBadRequest(Exception exception) {
		ProblemDetail detail = ProblemDetail.forStatusAndDetail(
				HttpStatus.BAD_REQUEST, "The request is malformed or invalid");
		detail.setType(URI.create("urn:incident-triage:problem:bad-request"));
		detail.setTitle("Bad request");
		return detail;
	}
}
