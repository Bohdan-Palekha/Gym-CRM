package com.gymcrm.controller;

import com.gymcrm.service.TraineeService;
import com.gymcrm.service.TrainerService;
import com.gymcrm.service.TrainingService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Object-level authorization matrix (OWASP API1, BOLA). Runs the real security filter chain and method security with
 * the three services mocked, so {@code verifyNoInteractions} proves the denial happens BEFORE any data access.
 * <p>
 * Request bodies are valid on purpose: {@code @PreAuthorize} runs after {@code @Valid} binding, so an invalid body
 * would answer 400 and hide a missing authorization rule.
 * <p>
 * Real tokens and real users are covered end to end in {@link OwnershipEndToEndSecurityTest}.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:gymcrm_ownership_it;DB_CLOSE_DELAY=-1;MODE=MySQL",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.hikari.maximum-pool-size=3",
})
@AutoConfigureMockMvc
@DisplayName("Ownership checks: user A can never reach user B's data")
class OwnershipSecurityTest {

    private static final String PROFILE_BODY = """
            {"firstName":"Changed","lastName":"Name","isActive":true}""";
    private static final String STATUS_BODY = """
            {"isActive":false}""";
    private static final String TRAINER_LIST_BODY = """
            {"trainerUsernames":["someone.else"]}""";
    private static final String TRAINING_BODY = """
            {"traineeUsername":"%s","trainerUsername":"%s","trainingName":"Morning Yoga",
             "trainingDate":"2030-01-15","trainingDuration":60}""";

    /** One handler under test; {@code {u}} is replaced with the account the caller tries to reach. */
    record Route(String name, HttpMethod method, String path, String body) {
        MockHttpServletRequestBuilder against(String username) {
            MockHttpServletRequestBuilder builder = request(method, path.replace("{u}", username));
            if (body != null) {
                builder.contentType(MediaType.APPLICATION_JSON).content(body);
            }
            return builder;
        }

        @Override
        public String toString() {
            return name;
        }
    }

    static Stream<Route> traineeRoutes() {
        return Stream.of(
                new Route("GET    /api/trainees/{u}", HttpMethod.GET, "/api/trainees/{u}", null),
                new Route("PUT    /api/trainees/{u}", HttpMethod.PUT, "/api/trainees/{u}", PROFILE_BODY),
                new Route("DELETE /api/trainees/{u}", HttpMethod.DELETE, "/api/trainees/{u}", null),
                new Route("PATCH  /api/trainees/{u}/status", HttpMethod.PATCH, "/api/trainees/{u}/status", STATUS_BODY),
                new Route("GET    /api/trainees/{u}/trainings", HttpMethod.GET, "/api/trainees/{u}/trainings", null),
                new Route("GET    /api/trainees/{u}/unassigned-trainers", HttpMethod.GET,
                        "/api/trainees/{u}/unassigned-trainers", null),
                new Route("PUT    /api/trainees/{u}/trainers", HttpMethod.PUT, "/api/trainees/{u}/trainers",
                        TRAINER_LIST_BODY));
    }

    static Stream<Route> trainerRoutes() {
        return Stream.of(
                new Route("GET    /api/trainers/{u}", HttpMethod.GET, "/api/trainers/{u}", null),
                new Route("PUT    /api/trainers/{u}", HttpMethod.PUT, "/api/trainers/{u}", PROFILE_BODY),
                new Route("PATCH  /api/trainers/{u}/status", HttpMethod.PATCH, "/api/trainers/{u}/status", STATUS_BODY),
                new Route("GET    /api/trainers/{u}/trainings", HttpMethod.GET, "/api/trainers/{u}/trainings", null));
    }

    static Stream<Route> allUsernameRoutes() {
        return Stream.concat(traineeRoutes(), trainerRoutes());
    }

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private TraineeService traineeService;
    @MockitoBean
    private TrainerService trainerService;
    @MockitoBean
    private TrainingService trainingService;

    private void assertNoDataAccess() {
        verifyNoInteractions(traineeService, trainerService, trainingService);
    }

    //different handlers delegate to different services, so "the owner got through" means: some service was reached
    private boolean anyServiceReached() {
        return Stream.of(traineeService, trainerService, trainingService)
                .anyMatch(mock -> !Mockito.mockingDetails(mock).getInvocations().isEmpty());
    }

    @Nested
    @DisplayName("a trainee")
    class AsTrainee {

        @ParameterizedTest(name = "{0}: another trainee's account -> 403")
        @MethodSource("com.gymcrm.controller.OwnershipSecurityTest#traineeRoutes")
        @WithMockUser(username = "alice.a", roles = "TRAINEE")
        void cannotReachAnotherTraineesAccount(Route route) throws Exception {
            mvc.perform(route.against("bob.b"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.status").value(403));
            assertNoDataAccess();
        }

        @ParameterizedTest(name = "{0}: a trainer's account -> 403")
        @MethodSource("com.gymcrm.controller.OwnershipSecurityTest#trainerRoutes")
        @WithMockUser(username = "alice.a", roles = "TRAINEE")
        void cannotReachATrainersAccount(Route route) throws Exception {
            mvc.perform(route.against("marcus.t")).andExpect(status().isForbidden());
            assertNoDataAccess();
        }

        @ParameterizedTest(name = "{0}: own account passes authorization")
        @MethodSource("com.gymcrm.controller.OwnershipSecurityTest#traineeRoutes")
        @WithMockUser(username = "alice.a", roles = "TRAINEE")
        void canReachOwnAccount(Route route) throws Exception {
            int status = mvc.perform(route.against("alice.a")).andReturn().getResponse().getStatus();
            //the mocked service returns null, so the handler itself may still fail (not a security matter);
            //what matters: authorization let the call through and the service was reached
            assertNotEquals(401, status);
            assertNotEquals(403, status);
            assertTrue(anyServiceReached(), "a service must be reached for the owner");
        }
    }

    @Nested
    @DisplayName("a trainer")
    class AsTrainer {

        @ParameterizedTest(name = "{0}: another trainer's account -> 403")
        @MethodSource("com.gymcrm.controller.OwnershipSecurityTest#trainerRoutes")
        @WithMockUser(username = "marcus.t", roles = "TRAINER")
        void cannotReachAnotherTrainersAccount(Route route) throws Exception {
            mvc.perform(route.against("diana.d")).andExpect(status().isForbidden());
            assertNoDataAccess();
        }

        @ParameterizedTest(name = "{0}: a trainee's account -> 403")
        @MethodSource("com.gymcrm.controller.OwnershipSecurityTest#traineeRoutes")
        @WithMockUser(username = "marcus.t", roles = "TRAINER")
        void cannotReachATraineesAccount(Route route) throws Exception {
            mvc.perform(route.against("alice.a")).andExpect(status().isForbidden());
            assertNoDataAccess();
        }

        @ParameterizedTest(name = "{0}: own account passes authorization")
        @MethodSource("com.gymcrm.controller.OwnershipSecurityTest#trainerRoutes")
        @WithMockUser(username = "marcus.t", roles = "TRAINER")
        void canReachOwnAccount(Route route) throws Exception {
            int status = mvc.perform(route.against("marcus.t")).andReturn().getResponse().getStatus();
            assertNotEquals(401, status);
            assertNotEquals(403, status);
            assertTrue(anyServiceReached(), "a service must be reached for the owner");
        }
    }

    @Nested
    @DisplayName("role and identity must both match")
    class RoleConfusion {

        @ParameterizedTest(name = "{0}: right username, wrong role -> 403")
        @MethodSource("com.gymcrm.controller.OwnershipSecurityTest#allUsernameRoutes")
        @WithMockUser(username = "dual.name", roles = "SOMETHING_ELSE")
        void rightUsernameWrongRole_isForbidden(Route route) throws Exception {
            mvc.perform(route.against("dual.name")).andExpect(status().isForbidden());
            assertNoDataAccess();
        }

        @ParameterizedTest(name = "victim \"{0}\" -> same 403 and same message")
        @ValueSource(strings = {"bob.b", "no.such.user"})
        @DisplayName("the answer is identical whether the other account exists or not (no username enumeration)")
        @WithMockUser(username = "alice.a", roles = "TRAINEE")
        void forbiddenAnswer_doesNotRevealWhetherTheOtherAccountExists(String victim) throws Exception {
            mvc.perform(request(HttpMethod.GET, "/api/trainees/" + victim))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.status").value(403))
                    .andExpect(jsonPath("$.message").value("You do not have permission to perform this action."));
            assertNoDataAccess();
        }
    }

    @Nested
    @DisplayName("scheduling a training (POST /api/trainings)")
    class SchedulingATraining {

        @Test
        @DisplayName("a user who is neither the trainee nor the trainer of the training -> 403")
        @WithMockUser(username = "carol.c", roles = "TRAINEE")
        void nonParticipant_isForbidden() throws Exception {
            mvc.perform(request(HttpMethod.POST, "/api/trainings")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(TRAINING_BODY.formatted("alice.a", "marcus.t")))
                    .andExpect(status().isForbidden());
            assertNoDataAccess();
        }

        @Test
        @DisplayName("the trainee named in the request may schedule it")
        @WithMockUser(username = "alice.a", roles = "TRAINEE")
        void trainee_participant_isAllowed() throws Exception {
            mvc.perform(request(HttpMethod.POST, "/api/trainings")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(TRAINING_BODY.formatted("alice.a", "marcus.t")))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("the trainer named in the request may schedule it")
        @WithMockUser(username = "marcus.t", roles = "TRAINER")
        void trainer_participant_isAllowed() throws Exception {
            mvc.perform(request(HttpMethod.POST, "/api/trainings")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(TRAINING_BODY.formatted("alice.a", "marcus.t")))
                    .andExpect(status().isOk());
        }
    }

    @Nested
    @DisplayName("without any token")
    class Anonymous {

        @ParameterizedTest(name = "{0} -> 401")
        @MethodSource("com.gymcrm.controller.OwnershipSecurityTest#allUsernameRoutes")
        void everyUsernameRoute_requiresAuthentication(Route route) throws Exception {
            mvc.perform(route.against("alice.a")).andExpect(status().isUnauthorized());
            assertNoDataAccess();
        }
    }
}
