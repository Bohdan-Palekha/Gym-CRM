package com.gymcrm.workload.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.time.LocalDate;
import java.util.UUID;

@Schema(description = "A single training session's effect on a trainer's monthly workload")
public record TrainerWorkloadRequest(

        @Schema(description = "Trainer's unique username", example = "Bob.Jones")
        @NotBlank(message = "trainerUsername must not be blank")
        String trainerUsername,

        @Schema(description = "Trainer's first name", example = "Bob")
        @NotBlank(message = "trainerFirstName must not be blank")
        String trainerFirstName,

        @Schema(description = "Trainer's last name", example = "Jones")
        @NotBlank(message = "trainerLastName must not be blank")
        String trainerLastName,

        @Schema(description = "Whether the trainer is currently active", example = "true")
        @JsonProperty("isActive")
        boolean isActive,

        @Schema(description = "Date the training session takes place", example = "2026-08-15")
        @NotNull(message = "trainingDate must not be null")
        LocalDate trainingDate,

        @Schema(description = "Training duration in minutes", example = "60")
        @Positive(message = "trainingDuration must be positive")
        int trainingDuration,

        @Schema(description = "Whether this training was added or cancelled", example = "ADD")
        @NotNull(message = "actionType must not be null")
        ActionType actionType,
        @Schema(description = "Identifies one business event across broker redeliveries; a repeated id is applied only once. "
                + "Absent on messages from producers that predate the outbox (those cannot be de-duplicated)",
                example = "3f6c1d1e-8a54-4a0e-9c64-5b0d4b8a7e21")
        UUID eventId
) {
    //shape without an event id (pre-outbox producers, the demo publisher): applied without de-duplication
    public TrainerWorkloadRequest(String trainerUsername, String trainerFirstName, String trainerLastName,
                                  boolean isActive, LocalDate trainingDate, int trainingDuration,
                                  ActionType actionType) {
        this(trainerUsername, trainerFirstName, trainerLastName, isActive, trainingDate, trainingDuration,
                actionType, null);
    }
}
