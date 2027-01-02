package com.amltech.incidenttriage.incident.api;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Propagates or generates a bounded correlation ID for every API request. */
@Component
public class CorrelationIdFilter extends OncePerRequestFilter {

	public static final String HEADER = "X-Correlation-ID";

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
			FilterChain filterChain) throws ServletException, IOException {
		String correlationId = request.getHeader(HEADER);
		if (correlationId != null && (correlationId.chars().anyMatch(Character::isISOControl)
				|| correlationId.trim().length() > 255)) {
			response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
			response.setContentType("application/problem+json");
			response.setCharacterEncoding("UTF-8");
			response.getWriter().write("{\"type\":\"urn:incident-triage:problem:invalid-correlation-id\",\"title\":\"Invalid correlation ID\",\"status\":400,\"detail\":\"X-Correlation-ID is invalid\"}");
			return;
		}
		if (correlationId == null || correlationId.isBlank()) {
			correlationId = UUID.randomUUID().toString();
		} else {
			correlationId = correlationId.trim();
		}
		request.setAttribute(HEADER, correlationId);
		response.setHeader(HEADER, correlationId);
		filterChain.doFilter(request, response);
	}
}
