package com.gymcrm.outbox;

import com.gymcrm.client.dto.ActionType;
import com.gymcrm.client.dto.TrainerWorkloadRequest;
import com.gymcrm.model.Trainer;
import com.gymcrm.model.Training;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * One workload notification waiting to be published. Written in the same transaction as the training change it
 * describes, so it exists if and only if that change was committed.
 * <p>
 * The trainer fields are a snapshot taken at that moment, not a reference: the message must describe what happened
 * then, even if the trainer is renamed or the training deleted before the relay gets to it.
 */
@Entity
@Table(name = "outbox_event")
@Getter
@Setter
@NoArgsConstructor
public class OutboxEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "event_id", nullable = false, updatable = false, length = 36)
    private String eventId;

    @Column(name = "trainer_username", nullable = false, updatable = false)
    private String trainerUsername;

    @Column(name = "trainer_first_name", nullable = false, updatable = false)
    private String trainerFirstName;

    @Column(name = "trainer_last_name", nullable = false, updatable = false)
    private String trainerLastName;

    @Column(name = "trainer_active", nullable = false, updatable = false)
    private boolean trainerActive;

    @Column(name = "training_date", nullable = false, updatable = false)
    private LocalDate trainingDate;

    @Column(name = "duration_minutes", nullable = false, updatable = false)
    private int durationMinutes;

    @Column(name = "action_type", nullable = false, updatable = false, length = 16)
    private String actionType;

    @Column(name = "transaction_id", updatable = false, length = 100)
    private String transactionId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "sent_at")
    private LocalDateTime sentAt;

    @Column(name = "attempts", nullable = false)
    private int attempts;

    public static OutboxEvent of(Training training, ActionType action, String transactionId, LocalDateTime now) {
        Trainer trainer = training.getTrainer();
        OutboxEvent event = new OutboxEvent();
        event.eventId = UUID.randomUUID().toString();
        event.trainerUsername = trainer.getUsername();
        event.trainerFirstName = trainer.getFirstName();
        event.trainerLastName = trainer.getLastName();
        event.trainerActive = trainer.isActive();
        event.trainingDate = training.getTrainingDate();
        event.durationMinutes = training.getDurationMinutes();
        event.actionType = action.name();
        event.transactionId = transactionId;
        event.createdAt = now;
        return event;
    }

    /** The wire message; the id is the same on every redelivery of this row. */
    public TrainerWorkloadRequest toRequest() {
        return new TrainerWorkloadRequest(trainerUsername, trainerFirstName, trainerLastName, trainerActive,
                trainingDate, durationMinutes, ActionType.valueOf(actionType), UUID.fromString(eventId));
    }

    public void markSent(LocalDateTime now) {
        this.sentAt = now;
        this.attempts++;
    }

    public void recordFailedAttempt() {
        this.attempts++;
    }
}
