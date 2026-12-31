package com.amltech.incidenttriage.incident.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class IncidentLifecycleTest {

	private static final Instant CREATED_AT = Instant.parse("2026-12-30T10:00:00Z");

	@ParameterizedTest(name = "{0} -> {1}")
	@MethodSource("allowedTransitions")
	void allowedTransitionsUpdateStatus(IncidentStatus current, IncidentStatus target) {
		Incident incident = incidentAt(current);
		Instant at = CREATED_AT.plusSeconds(10);

		incident.transitionTo(target, at);

		assertEquals(target, incident.status());
		assertEquals(at, incident.updatedAt());
	}

	@ParameterizedTest(name = "{0} -> {1}")
	@MethodSource("allStatusPairs")
	void disallowedTransitionsAreRejected(IncidentStatus current, IncidentStatus target) {
		if (isAllowed(current, target)) {
			return;
		}
		Incident incident = incidentAt(current);

		assertThrows(IllegalStateException.class,
				() -> incident.transitionTo(target, CREATED_AT.plusSeconds(10)));
	}

	@ParameterizedTest(name = "terminal status {0} rejects every target")
	@MethodSource("terminalStatuses")
	void terminalStatusesRejectEveryTransition(IncidentStatus terminal) {
		Incident incident = incidentAt(terminal);
		for (IncidentStatus target : IncidentStatus.values()) {
			assertThrows(IllegalStateException.class,
					() -> incident.transitionTo(target, CREATED_AT.plusSeconds(10)));
		}
	}

	static Stream<Arguments> allowedTransitions() {
		return Stream.of(
				Arguments.of(IncidentStatus.OPEN, IncidentStatus.TRIAGING),
				Arguments.of(IncidentStatus.OPEN, IncidentStatus.CANCELLED),
				Arguments.of(IncidentStatus.TRIAGING, IncidentStatus.UNDER_INVESTIGATION),
				Arguments.of(IncidentStatus.TRIAGING, IncidentStatus.OPEN),
				Arguments.of(IncidentStatus.UNDER_INVESTIGATION, IncidentStatus.MITIGATING),
				Arguments.of(IncidentStatus.UNDER_INVESTIGATION, IncidentStatus.OPEN),
				Arguments.of(IncidentStatus.MITIGATING, IncidentStatus.MONITORING),
				Arguments.of(IncidentStatus.MITIGATING, IncidentStatus.UNDER_INVESTIGATION),
				Arguments.of(IncidentStatus.MONITORING, IncidentStatus.RESOLVED),
				Arguments.of(IncidentStatus.MONITORING, IncidentStatus.UNDER_INVESTIGATION),
				Arguments.of(IncidentStatus.RESOLVED, IncidentStatus.CLOSED),
				Arguments.of(IncidentStatus.RESOLVED, IncidentStatus.UNDER_INVESTIGATION)
		);
	}

	static Stream<Arguments> allStatusPairs() {
		List<Arguments> pairs = new ArrayList<>();
		for (IncidentStatus current : IncidentStatus.values()) {
			for (IncidentStatus target : IncidentStatus.values()) {
				pairs.add(Arguments.of(current, target));
			}
		}
		return pairs.stream();
	}

	static Stream<IncidentStatus> terminalStatuses() {
		return Stream.of(IncidentStatus.CLOSED, IncidentStatus.CANCELLED);
	}

	private static boolean isAllowed(IncidentStatus current, IncidentStatus target) {
		return switch (current) {
			case OPEN -> target == IncidentStatus.TRIAGING || target == IncidentStatus.CANCELLED;
			case TRIAGING -> target == IncidentStatus.UNDER_INVESTIGATION || target == IncidentStatus.OPEN;
			case UNDER_INVESTIGATION -> target == IncidentStatus.MITIGATING || target == IncidentStatus.OPEN;
			case MITIGATING -> target == IncidentStatus.MONITORING || target == IncidentStatus.UNDER_INVESTIGATION;
			case MONITORING -> target == IncidentStatus.RESOLVED || target == IncidentStatus.UNDER_INVESTIGATION;
			case RESOLVED -> target == IncidentStatus.CLOSED || target == IncidentStatus.UNDER_INVESTIGATION;
			case CLOSED, CANCELLED -> false;
		};
	}

	private static Incident incidentAt(IncidentStatus target) {
		Incident incident = Incident.create(
				UUID.randomUUID(), null, "Synthetic lifecycle incident", null, IncidentSource.SIMULATOR,
				null, null, null, null, null, null, null, null, null, null, CREATED_AT, null, null);
		if (target == IncidentStatus.OPEN) {
			return incident;
		}

		if (target == IncidentStatus.CANCELLED) {
			incident.cancel(CREATED_AT.plusSeconds(1));
			return incident;
		}
		if (target == IncidentStatus.TRIAGING) {
			incident.beginTriaging(CREATED_AT.plusSeconds(1));
			return incident;
		}
		if (target == IncidentStatus.UNDER_INVESTIGATION) {
			incident.beginTriaging(CREATED_AT.plusSeconds(1));
			incident.beginInvestigation(CREATED_AT.plusSeconds(2));
			return incident;
		}
		if (target == IncidentStatus.MITIGATING) {
			incident.beginTriaging(CREATED_AT.plusSeconds(1));
			incident.beginInvestigation(CREATED_AT.plusSeconds(2));
			incident.beginMitigation(CREATED_AT.plusSeconds(3));
			return incident;
		}
		if (target == IncidentStatus.MONITORING) {
			incident.beginTriaging(CREATED_AT.plusSeconds(1));
			incident.beginInvestigation(CREATED_AT.plusSeconds(2));
			incident.beginMitigation(CREATED_AT.plusSeconds(3));
			incident.startMonitoring(CREATED_AT.plusSeconds(4));
			return incident;
		}
		if (target == IncidentStatus.RESOLVED) {
			incident.beginTriaging(CREATED_AT.plusSeconds(1));
			incident.beginInvestigation(CREATED_AT.plusSeconds(2));
			incident.beginMitigation(CREATED_AT.plusSeconds(3));
			incident.startMonitoring(CREATED_AT.plusSeconds(4));
			incident.resolve(CREATED_AT.plusSeconds(5));
			return incident;
		}
		if (target == IncidentStatus.CLOSED) {
			Incident resolved = incidentAt(IncidentStatus.RESOLVED);
			resolved.close(CREATED_AT.plusSeconds(6));
			return resolved;
		}
		throw new IllegalArgumentException("Unsupported target: " + target);
	}
}
