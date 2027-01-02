package com.amltech.incidenttriage.messaging.inbox;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.Map;
import java.util.TreeMap;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/** Stable envelope fingerprint for Kafka Inbox deduplication. */
public final class EnvelopeFingerprint {

	private EnvelopeFingerprint() {
	}

	/** Computes SHA-256 for the canonical semantic JSON representation. */
	public static String sha256(ObjectMapper objectMapper, String envelopeJson) {
		try {
			JsonNode root = objectMapper.readTree(envelopeJson);
			JsonNode canonicalRoot = canonicalize(root, objectMapper);
			String canonical = objectMapper.writeValueAsString(canonicalRoot);
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			return HexFormat.of().formatHex(digest.digest(canonical.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException("SHA-256 is unavailable", exception);
		}
	}

	private static JsonNode canonicalize(JsonNode node, ObjectMapper objectMapper) {
		if (node.isObject()) {
			Map<String, JsonNode> sorted = new TreeMap<>();
			Iterator<Map.Entry<String, JsonNode>> fields = node.properties().iterator();
			while (fields.hasNext()) {
				Map.Entry<String, JsonNode> field = fields.next();
				sorted.put(field.getKey(), canonicalize(field.getValue(), objectMapper));
			}
			ObjectNode object = objectMapper.createObjectNode();
			sorted.forEach(object::set);
			return object;
		}
		if (node.isArray()) {
			var array = objectMapper.createArrayNode();
			for (JsonNode element : node) {
				array.add(canonicalize(element, objectMapper));
			}
			return array;
		}
		return node;
	}
}
