package com.gymcrm.outbox;

import com.gymcrm.client.dto.ActionType;
import com.gymcrm.client.event.TrainingAddedEvent;
import com.gymcrm.client.event.TrainingsRemovedEvent;
import com.gymcrm.model.Trainer;
import com.gymcrm.model.Training;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
@DisplayName("OutboxRecorder")
class OutboxRecorderTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2030-01-15T10:00:00Z"), ZoneOffset.UTC);

    @Mock
    private OutboxEventRepository repository;

    private OutboxRecorder recorder;

    @BeforeEach
    void setUp() {
        recorder = new OutboxRecorder(repository, CLOCK);
    }

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    private static Training training(String trainerUsername, int minutes) {
        Trainer trainer = new Trainer();
        trainer.setUsername(trainerUsername);
        trainer.setFirstName("John");
        trainer.setLastName("Smith");
        trainer.setActive(true);
        Training training = new Training();
        training.setTrainer(trainer);
        training.setTrainingDate(LocalDate.of(2026, 3, 1));
        training.setDurationMinutes(minutes);
        return training;
    }

    @Test
    @DisplayName("a added training becomes one pending ADD row with a snapshot of the trainer and the correlation id")
    void trainingAdded_recordsOnePendingAddRow() {
        MDC.put("transactionId", "txn-7");

        recorder.onTrainingAdded(new TrainingAddedEvent(this, training("john.smith", 60)));

        ArgumentCaptor<OutboxEvent> captor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(repository).save(captor.capture());
        OutboxEvent row = captor.getValue();
        assertEquals("john.smith", row.getTrainerUsername());
        assertEquals("John", row.getTrainerFirstName());
        assertTrue(row.isTrainerActive());
        assertEquals(LocalDate.of(2026, 3, 1), row.getTrainingDate());
        assertEquals(60, row.getDurationMinutes());
        assertEquals("ADD", row.getActionType());
        assertEquals("txn-7", row.getTransactionId());
        assertEquals(LocalDateTime.of(2030, 1, 15, 10, 0), row.getCreatedAt());
        assertNull(row.getSentAt(), "a fresh row is pending");
        assertEquals(0, row.getAttempts());
        assertNotNull(UUID.fromString(row.getEventId()), "the event id must be a UUID");
    }

    @Test
    @DisplayName("removed trainings become one DELETE row each, each with its own event id")
    void trainingsRemoved_recordsOneDeleteRowPerTraining() {
        recorder.onTrainingsRemoved(new TrainingsRemovedEvent(this,
                List.of(training("a.trainer", 30), training("b.trainer", 45))));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<OutboxEvent>> captor = ArgumentCaptor.forClass(List.class);
        verify(repository).saveAll(captor.capture());
        List<OutboxEvent> rows = captor.getValue();
        assertEquals(2, rows.size());
        assertEquals(List.of("a.trainer", "b.trainer"), rows.stream().map(OutboxEvent::getTrainerUsername).toList());
        assertTrue(rows.stream().allMatch(r -> r.getActionType().equals(ActionType.DELETE.name())));
        assertTrue(rows.get(0).getEventId() != null && !rows.get(0).getEventId().equals(rows.get(1).getEventId()));
        assertNull(rows.get(0).getTransactionId(), "no MDC value, no transaction id");
    }
}
