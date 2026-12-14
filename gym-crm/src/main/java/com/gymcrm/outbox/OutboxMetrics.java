package com.gymcrm.outbox;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.stereotype.Component;

/**
 * {@code gym_outbox_pending}: notifications committed but not yet accepted by the broker. A value that keeps growing
 * means the broker is down or a row cannot be published, and workload-service is falling behind: alert on it.
 */
@Component
public class OutboxMetrics implements MeterBinder {

    private final OutboxProbe probe;

    public OutboxMetrics(OutboxProbe probe) {
        this.probe = probe;
    }

    @Override
    public void bindTo(MeterRegistry registry) {
        //through the probe, not the repository: a scrape must not print a hibernate statement either
        Gauge.builder("gym.outbox.pending", probe, OutboxProbe::pendingCount)
                .description("Workload notifications committed but not yet published to the broker")
                .register(registry);
    }
}
