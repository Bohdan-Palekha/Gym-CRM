package com.gymcrm.outbox;

import com.gymcrm.client.dto.ActionType;
import com.gymcrm.client.event.TrainingAddedEvent;
import com.gymcrm.client.event.TrainingsRemovedEvent;
import com.gymcrm.logging.TransactionLoggingFilter;
import com.gymcrm.model.Training;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Turns the domain events published by TrainingService / TraineeService into outbox rows.
 * <p>
 * These are plain synchronous listeners, deliberately not {@code @TransactionalEventListener}: they run INSIDE the
 * publisher's transaction, so the row is committed (or rolled back) atomically with the training change. The
 * {@code MANDATORY} propagation turns "someone published the event outside a transaction" into an immediate error
 * instead of a silently unreliable notification.
 */
@Component
public class OutboxRecorder {

    private final OutboxEventRepository repository;
    private final Clock clock;

    @Autowired
    public OutboxRecorder(OutboxEventRepository repository) {
        this(repository, Clock.systemUTC());
    }

    OutboxRecorder(OutboxEventRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void onTrainingAdded(TrainingAddedEvent event) {
        repository.save(record(event.getTraining(), ActionType.ADD));
    }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void onTrainingsRemoved(TrainingsRemovedEvent event) {
        List<OutboxEvent> rows = event.getTrainings().stream()
                .map(training -> record(training, ActionType.DELETE))
                .toList();
        repository.saveAll(rows);
    }

    private OutboxEvent record(Training training, ActionType action) {
        return OutboxEvent.of(training, action,
                MDC.get(TransactionLoggingFilter.TRANSACTION_ID_MDC_KEY), LocalDateTime.now(clock));
    }
}
