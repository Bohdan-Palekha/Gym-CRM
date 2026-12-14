package com.gymcrm.client.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.LocalDate;
import java.util.UUID;
//separete from workload service
//eventId identifies 1 business event across redeliveries, so the consumer can apply it exactly once
//(the broker delivers at least once). Same JSON field name on both sides, see TrainerWorkloadRequest in the workload service
public record TrainerWorkloadRequest(

        String trainerUsername,

        String trainerFirstName,

        String trainerLastName,

        @JsonProperty("isActive")
        boolean isActive,

        LocalDate trainingDate,

        int trainingDuration,

        ActionType actionType,
        UUID eventId
) {
    //pre-outbox shape
    // no event id, so the consumer cannot de-duplicate it
    public TrainerWorkloadRequest(String trainerUsername, String trainerFirstName, String trainerLastName,
                                  boolean isActive, LocalDate trainingDate, int trainingDuration,
                                  ActionType actionType) {
        this(trainerUsername, trainerFirstName, trainerLastName, isActive, trainingDate, trainingDuration,
                actionType, null);
    }
}
