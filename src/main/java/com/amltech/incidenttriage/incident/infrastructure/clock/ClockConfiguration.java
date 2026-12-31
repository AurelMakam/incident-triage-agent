package com.amltech.incidenttriage.incident.infrastructure.clock;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Provides the application clock for reproducible timestamps. */
@Configuration
public class ClockConfiguration {

	/** Creates the UTC system clock used by incident processing. */
	@Bean
	public Clock clock() {
		return Clock.systemUTC();
	}
}
