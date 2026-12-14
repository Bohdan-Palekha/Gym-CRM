package com.gymcrm.workload.dto;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pins the wire format of the message gym-crm sends and trainer-workload-service receives.
 * <p>
 * The two services each own a COPY of this record, so nothing but a test can notice them drifting apart. The identical
 * test, with the identical JSON literal, lives in the other service: change the contract in both or neither.
 * <p>
 * It also records a Jackson 3 default that differs from Jackson 2: a missing or null primitive is rejected
 * (FAIL_ON_NULL_FOR_PRIMITIVES). Jackson 2 silently turned a missing {@code isActive} into {@code false}, which would
 * have marked an active trainer inactive. The field name is {@code isActive}, not {@code active}.
 */
@DisplayName("TrainerWorkloadRequest wire format (must be identical in gym-crm and trainer-workload-service)")
class TrainerWorkloadRequestWireFormatTest {

    //same settings Spring Boot applies to its JsonMapper where they matter here (unknown properties are tolerated)
    private static final JsonMapper MAPPER = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    private static final String GOLDEN_JSON = "{\"trainerUsername\":\"john.smith\",\"trainerFirstName\":\"John\","
            + "\"trainerLastName\":\"Smith\",\"isActive\":true,\"trainingDate\":\"2026-03-01\","
            + "\"trainingDuration\":60,\"actionType\":\"ADD\",\"eventId\":\"11111111-2222-3333-4444-555555555555\"}";

    private static final String WITHOUT_IS_ACTIVE = "\"trainerUsername\":\"john.smith\",\"trainerFirstName\":\"John\","
            + "\"trainerLastName\":\"Smith\",\"trainingDate\":\"2026-03-01\",\"trainingDuration\":60,\"actionType\":\"ADD\"";

    private static final TrainerWorkloadRequest GOLDEN = new TrainerWorkloadRequest("john.smith", "John", "Smith", true,
            LocalDate.of(2026, 3, 1), 60, ActionType.ADD, UUID.fromString("11111111-2222-3333-4444-555555555555"));

    @Test
    @DisplayName("serializes to exactly the agreed property names, with isActive spelled isActive")
    void serialization_usesTheAgreedPropertyNames() {
        String json = MAPPER.writeValueAsString(GOLDEN);

        Map<String, Object> properties = JsonPath.read(json, "$");
        assertEquals(Set.of("trainerUsername", "trainerFirstName", "trainerLastName", "isActive", "trainingDate",
                "trainingDuration", "actionType", "eventId"), properties.keySet());
        assertEquals(true, properties.get("isActive"));
        assertEquals("2026-03-01", properties.get("trainingDate"), "dates travel as ISO strings, not as arrays or timestamps");
        assertEquals("ADD", properties.get("actionType"));
    }

    @Test
    @DisplayName("reads the agreed JSON back into the same record")
    void deserialization_readsTheAgreedJson() {
        assertEquals(GOLDEN, MAPPER.readValue(GOLDEN_JSON, TrainerWorkloadRequest.class));
        assertEquals(GOLDEN, MAPPER.readValue(MAPPER.writeValueAsString(GOLDEN), TrainerWorkloadRequest.class));
    }

    @Test
    @DisplayName("a message from a producer that predates event ids is still accepted (rolling deploys)")
    void messageWithoutEventId_isAccepted() {
        String legacy = "{" + WITHOUT_IS_ACTIVE + ",\"isActive\":true}";

        TrainerWorkloadRequest request = MAPPER.readValue(legacy, TrainerWorkloadRequest.class);

        assertNull(request.eventId());
        assertTrue(request.isActive());
    }

    @Test
    @DisplayName("an unknown extra property is ignored, so the producer can add a field before the consumer is deployed")
    void unknownProperty_isIgnored() {
        String withFutureField = GOLDEN_JSON.substring(0, GOLDEN_JSON.length() - 1) + ",\"someFutureField\":42}";

        assertEquals(GOLDEN, MAPPER.readValue(withFutureField, TrainerWorkloadRequest.class));
    }

    @Test
    @DisplayName("isActive missing, null or spelled 'active' is rejected: never silently read as an inactive trainer")
    void missingNullOrMisspelledIsActive_isRejected() {
        for (String json : new String[]{
                "{" + WITHOUT_IS_ACTIVE + "}",
                "{" + WITHOUT_IS_ACTIVE + ",\"isActive\":null}",
                "{" + WITHOUT_IS_ACTIVE + ",\"active\":true}"}) {
            assertThrows(JacksonException.class, () -> MAPPER.readValue(json, TrainerWorkloadRequest.class), json);
        }
    }
}
