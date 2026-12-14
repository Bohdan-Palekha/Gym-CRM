package com.gymcrm.outbox;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Activates the scheduler that drives {@link OutboxRelay}. */
@Configuration
@EnableScheduling
public class OutboxConfig {
}
