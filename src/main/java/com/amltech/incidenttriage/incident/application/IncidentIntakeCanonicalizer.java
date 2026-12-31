package com.amltech.incidenttriage.incident.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.HexFormat;

/** Creates a stable semantic fingerprint for incident intake replay. */
public final class IncidentIntakeCanonicalizer {

	private IncidentIntakeCanonicalizer() {
	}

	/** Computes a SHA-256 fingerprint from caller-submitted incident and evidence fields. */
	public static String fingerprint(IncidentIntakeCommand command) {
		StringBuilder canonical = new StringBuilder();
		append(canonical, "externalReference", command.externalReference());
		append(canonical, "title", command.title());
		append(canonical, "description", command.description());
		append(canonical, "source", command.source() == null ? null : command.source().name());
		append(canonical, "applicationName", command.applicationName());
		append(canonical, "affectedService", command.affectedService());
		append(canonical, "environment", command.environment() == null ? null : command.environment().name());
		append(canonical, "detectedAt", command.detectedAt() == null ? null : command.detectedAt().toString());

		command.evidence().stream()
				.sorted(Comparator
						.comparing((IncidentIntakeCommand.EvidenceCommand evidence) -> evidence.type().name())
						.thenComparing(IncidentIntakeCommand.EvidenceCommand::resourceReference, Comparator.nullsFirst(Comparator.naturalOrder()))
						.thenComparing(IncidentIntakeCommand.EvidenceCommand::sourceSystem, Comparator.nullsFirst(Comparator.naturalOrder()))
						.thenComparing(IncidentIntakeCommand.EvidenceCommand::description, Comparator.nullsFirst(Comparator.naturalOrder()))
						.thenComparing(evidence -> evidence.observedAt() == null ? null : evidence.observedAt().toString(), Comparator.nullsFirst(Comparator.naturalOrder()))
						.thenComparing(IncidentIntakeCommand.EvidenceCommand::contentHash, Comparator.nullsFirst(Comparator.naturalOrder())))
				.forEach(evidence -> {
					append(canonical, "evidence.type", evidence.type().name());
					append(canonical, "evidence.sourceSystem", evidence.sourceSystem());
					append(canonical, "evidence.resourceReference", evidence.resourceReference());
					append(canonical, "evidence.description", evidence.description());
					append(canonical, "evidence.observedAt", evidence.observedAt() == null ? null : evidence.observedAt().toString());
					append(canonical, "evidence.contentHash", evidence.contentHash());
				});

		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			return HexFormat.of().formatHex(digest.digest(canonical.toString().getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException("SHA-256 is unavailable", exception);
		}
	}

	private static void append(StringBuilder canonical, String name, String value) {
		String normalized = value == null ? "" : value.trim();
		canonical.append(name.length()).append(':').append(name);
		canonical.append(normalized.length()).append(':').append(normalized);
	}
}
