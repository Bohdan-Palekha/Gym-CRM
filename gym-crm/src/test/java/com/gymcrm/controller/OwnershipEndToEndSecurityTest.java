package com.gymcrm.controller;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Same guarantee as {@link OwnershipSecurityTest}, but with nothing mocked: real registration, real JWTs, real
 * database. Every denied write is followed by a read as the victim to prove the data was left untouched.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:gymcrm_ownership_e2e_it;DB_CLOSE_DELAY=-1;MODE=MySQL",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.hikari.maximum-pool-size=3",
})
@AutoConfigureMockMvc
@DisplayName("Ownership checks end to end (real users, real tokens)")
class OwnershipEndToEndSecurityTest {

    /** A registered account: username plus the bearer token returned by the registration itself. */
    private record Account(String username, String token) {
        String bearer() {
            return "Bearer " + token;
        }
    }

    @Autowired
    private MockMvc mvc;

    private Account registerTrainee(String firstName, String lastName) throws Exception {
        String body = mvc.perform(post("/api/trainees").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"" + firstName + "\",\"lastName\":\"" + lastName + "\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return new Account(JsonPath.read(body, "$.username"), JsonPath.read(body, "$.token"));
    }

    private Account registerTrainer(String firstName, String lastName) throws Exception {
        String body = mvc.perform(post("/api/trainers").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"" + firstName + "\",\"lastName\":\"" + lastName
                                + "\",\"specialization\":\"YOGA\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return new Account(JsonPath.read(body, "$.username"), JsonPath.read(body, "$.token"));
    }

    @Test
    @DisplayName("a trainee reads their own profile but is refused another trainee's, for every verb")
    void trainee_cannotReadOrModifyAnotherTrainee() throws Exception {
        Account alice = registerTrainee("Alice", "Owner");
        Account bob = registerTrainee("Bob", "Victim");

        mvc.perform(get("/api/trainees/" + alice.username()).header(HttpHeaders.AUTHORIZATION, alice.bearer()))
                .andExpect(status().isOk());

        mvc.perform(get("/api/trainees/" + bob.username()).header(HttpHeaders.AUTHORIZATION, alice.bearer()))
                .andExpect(status().isForbidden());

        mvc.perform(put("/api/trainees/" + bob.username()).header(HttpHeaders.AUTHORIZATION, alice.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Hacked\",\"lastName\":\"Hacked\",\"isActive\":true}"))
                .andExpect(status().isForbidden());

        mvc.perform(patch("/api/trainees/" + bob.username() + "/status")
                        .header(HttpHeaders.AUTHORIZATION, alice.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"isActive\":false}"))
                .andExpect(status().isForbidden());

        mvc.perform(delete("/api/trainees/" + bob.username()).header(HttpHeaders.AUTHORIZATION, alice.bearer()))
                .andExpect(status().isForbidden());

        //the victim's data is exactly as it was: not renamed, not deactivated, not deleted
        mvc.perform(get("/api/trainees/" + bob.username()).header(HttpHeaders.AUTHORIZATION, bob.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Bob"))
                .andExpect(jsonPath("$.isActive").value(true));
    }

    @Test
    @DisplayName("trainers and trainees cannot cross into each other's accounts")
    void trainerAndTrainee_cannotCrossOver() throws Exception {
        Account trainee = registerTrainee("Cross", "Trainee");
        Account trainer = registerTrainer("Cross", "Trainer");

        mvc.perform(get("/api/trainees/" + trainee.username()).header(HttpHeaders.AUTHORIZATION, trainer.bearer()))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/trainers/" + trainer.username()).header(HttpHeaders.AUTHORIZATION, trainee.bearer()))
                .andExpect(status().isForbidden());

        mvc.perform(get("/api/trainers/" + trainer.username()).header(HttpHeaders.AUTHORIZATION, trainer.bearer()))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("an unknown username gets the same 403 as an existing one: accounts cannot be enumerated")
    void unknownAndExistingUsernames_areIndistinguishable() throws Exception {
        Account alice = registerTrainee("Enum", "Caller");
        Account bob = registerTrainee("Enum", "Target");

        for (String victim : new String[]{bob.username(), "no.such.account"}) {
            mvc.perform(get("/api/trainees/" + victim).header(HttpHeaders.AUTHORIZATION, alice.bearer()))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.message").value("You do not have permission to perform this action."));
        }
    }

    @Test
    @DisplayName("only the trainee or trainer of a training may schedule it")
    void training_canOnlyBeScheduledByAParticipant() throws Exception {
        Account trainee = registerTrainee("Sched", "Trainee");
        Account trainer = registerTrainer("Sched", "Trainer");
        Account outsider = registerTrainee("Sched", "Outsider");
        String body = "{\"traineeUsername\":\"" + trainee.username() + "\",\"trainerUsername\":\"" + trainer.username()
                + "\",\"trainingName\":\"Morning Yoga\",\"trainingDate\":\"2030-01-15\",\"trainingDuration\":60}";

        mvc.perform(post("/api/trainings").header(HttpHeaders.AUTHORIZATION, outsider.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/trainings").header(HttpHeaders.AUTHORIZATION, trainee.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());

        mvc.perform(post("/api/trainings").header(HttpHeaders.AUTHORIZATION, trainer.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());
    }
}
