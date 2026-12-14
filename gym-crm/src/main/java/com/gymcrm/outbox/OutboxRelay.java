package com.gymcrm.outbox;

import com.gymcrm.client.TrainerWorkloadPublisher;
import com.gymcrm.logging.TransactionLoggingFilter;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Publishes committed outbox rows to the broker, oldest first.
 * <ul>
 *   <li><b>At-least-once.</b> A row is stamped as sent only after the broker accepted the message, in the same
 *       transaction that holds its lock. If the process dies between the send and the commit, the row is published
 *       again; the consumer de-duplicates on the event id.</li>
 *   <li><b>Order.</b> The first failure ends the batch: later rows wait, so an ADD is never overtaken by the DELETE of
 *       the same training. The lock taken by the repository query keeps that true with several instances.</li>
 *   <li><b>Self-healing.</b> A broker outage just leaves rows pending ({@code gym.outbox.pending} gauge); they drain
 *       on the next poll once it is back.</li>
 * </ul>
 */
@Slf4j
@Component
public class OutboxRelay {

    private final OutboxEventRepository repository;
    private final OutboxProbe probe;
    private final TrainerWorkloadPublisher publisher;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final int batchSize;
    private final int retentionDays;

    @Autowired
    public OutboxRelay(OutboxEventRepository repository,
                       OutboxProbe probe,
                       TrainerWorkloadPublisher publisher,
                       PlatformTransactionManager transactionManager,
                       @Value("${gym.outbox.batch-size:50}") int batchSize,
                       @Value("${gym.outbox.retention-days:7}") int retentionDays) {
        this(repository, probe, publisher, new TransactionTemplate(transactionManager), Clock.systemUTC(), batchSize,
                retentionDays);
    }

    OutboxRelay(OutboxEventRepository repository, OutboxProbe probe, TrainerWorkloadPublisher publisher,
                TransactionTemplate transactionTemplate, Clock clock, int batchSize, int retentionDays) {
        this.repository = repository;
        this.probe = probe;
        this.publisher = publisher;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
        this.batchSize = batchSize;
        this.retentionDays = retentionDays;
    }

    /** Drains the backlog; keeps going while batches come back full. */
    @Scheduled(fixedDelayString = "${gym.outbox.poll-interval-ms:1000}")
    public void relayPending() {
        //idle ticks stop here: one silent JDBC lookup, no transaction, no ORM statement, nothing in the SQL log
        if (!probe.hasPending()) {
            return;
        }
        int published;
        do {
            Integer count = transactionTemplate.execute(status -> publishOneBatch());
            published = count == null ? 0 : count;
        } while (published == batchSize);
    }

    private int publishOneBatch() {
        List<OutboxEvent> batch = repository.findBySentAtIsNullOrderByIdAsc(PageRequest.ofSize(batchSize));
        int published = 0;
        for (OutboxEvent event : batch) {
            try {
                publish(event);
                event.markSent(LocalDateTime.now(clock));
                published++;
            } catch (RuntimeException failure) {
                event.recordFailedAttempt();
                log.warn("Outbox: could not publish event {} (trainer={}, action={}, attempt {}); it stays pending and "
                                + "later events wait behind it to keep the order: {}",
                        event.getEventId(), event.getTrainerUsername(), event.getActionType(), event.getAttempts(),
                        failure.toString());
                break;
            }
        }
        if (published > 0) {
            log.info("Outbox: published {} workload event(s)", published);
        }
        return published;
    }

    //the request thread that caused the event is long gone: restore its correlation id for the log lines and the
    //transactionId JMS property of this message
    private void publish(OutboxEvent event) {
        String transactionId = event.getTransactionId();
        boolean restoreMdc = transactionId != null && !transactionId.isBlank();
        if (restoreMdc) {
            MDC.put(TransactionLoggingFilter.TRANSACTION_ID_MDC_KEY, transactionId);
        }
        try {
            publisher.publish(event.toRequest());
        } finally {
            if (restoreMdc) {
                MDC.remove(TransactionLoggingFilter.TRANSACTION_ID_MDC_KEY);
            }
        }
    }

    /** Published rows are kept for a while (audit, debugging) and then removed so the table stays small. */
    @Scheduled(cron = "${gym.outbox.cleanup-cron:0 17 3 * * *}")
    public void purgePublished() {
        LocalDateTime cutoff = LocalDateTime.now(clock).minusDays(retentionDays);
        Integer removed = transactionTemplate.execute(status -> repository.deleteSentBefore(cutoff));
        log.info("Outbox: purged {} published event(s) older than {} day(s)", removed, retentionDays);
    }
}
