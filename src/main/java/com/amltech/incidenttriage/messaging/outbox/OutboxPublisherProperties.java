package com.amltech.incidenttriage.messaging.outbox;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Configuration for the opt-in scheduled outbox publisher. */
@ConfigurationProperties(prefix = "messaging.outbox")
public record OutboxPublisherProperties(
		boolean enabled,
		Duration pollInterval,
		int batchSize,
		Duration leaseDuration,
		Duration sendDeadline,
		int maxAttempts
) {

	/** Returns validated publisher configuration. */
	public OutboxPublisherProperties {
		if (batchSize < 1 || batchSize > 100) {
			throw new IllegalArgumentException("messaging.outbox.batch-size must be between 1 and 100");
		}
		if (leaseDuration == null || leaseDuration.isNegative() || leaseDuration.isZero()) {
			throw new IllegalArgumentException("messaging.outbox.lease-duration must be positive");
		}
		if (sendDeadline == null || sendDeadline.isNegative() || sendDeadline.isZero()) {
			throw new IllegalArgumentException("messaging.outbox.send-deadline must be positive");
		}
		if (sendDeadline.compareTo(leaseDuration) >= 0) {
			throw new IllegalArgumentException("messaging.outbox.send-deadline must be shorter than lease-duration");
		}
		if (pollInterval == null || pollInterval.isNegative() || pollInterval.isZero()) {
			throw new IllegalArgumentException("messaging.outbox.poll-interval must be positive");
		}
		if (maxAttempts < 1) {
			throw new IllegalArgumentException("messaging.outbox.max-attempts must be positive");
		}
	}
}
