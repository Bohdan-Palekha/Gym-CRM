package com.gymcrm;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

//datasource are supplied, test is self-contained
@AutoConfigureTestRestTemplate
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.datasource.url=jdbc:h2:mem:gymcrm_actuator_it;DB_CLOSE_DELAY=-1;MODE=MySQL",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.hikari.maximum-pool-size=3",
                "management.endpoints.web.exposure.include=health,info,metrics,prometheus",
                "management.endpoint.health.show-details=when-authorized",
                "management.endpoint.health.roles=ACTUATOR",
                "gym.actuator.username=scraper",
                "gym.actuator.password=" + ActuatorIntegrationTest.SCRAPER_PASSWORD,
                "management.prometheus.metrics.export.enabled=true",
                "info.app.name=Gym Application Test",
                "info.app.description=Gym CRM REST API test instance",
                "management.info.env.enabled=true"
        })
@DisplayName("Actuator wiring (tasks 2-4)")
class ActuatorIntegrationTest {

    static final String SCRAPER_PASSWORD = "test-scrape-secret-0123456789";

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    @DisplayName("GET /actuator/info returns the configured app info, not a blank {}")
    void infoEndpoint_returnsConfiguredAppInfo() {
        ResponseEntity<String> response = restTemplate.getForEntity("/actuator/info", String.class);

        assertTrue(response.getStatusCode().is2xxSuccessful());
        assertNotNull(response.getBody());
        // management.info.env.enabled must stay on, or info.app.* will stip showing
        assertTrue(response.getBody().contains("Gym Application Test"));
    }

    @Test
    @DisplayName("GET /actuator/health with the scraper credential is UP, with Boot's db check and the custom catalog check")
    void healthEndpoint_isUpAndListsCustomIndicators() {
        ResponseEntity<String> response = restTemplate.withBasicAuth("scraper", SCRAPER_PASSWORD)
                .getForEntity("/actuator/health", String.class);

        assertTrue(response.getStatusCode().is2xxSuccessful());
        assertNotNull(response.getBody());
        assertTrue(response.getBody().contains("\"status\":\"UP\""));
        //Boot's own DataSource indicator (the former hand-written "database" one is gone: Boot now owns the DataSource)
        assertTrue(response.getBody().contains("\"db\""));
        //custom business check: every TrainingTypeName constant has a row
        assertTrue(response.getBody().contains("trainingTypeCatalog"));
    }

    @Test
    @DisplayName("anonymous GET /actuator/health is UP but reveals no component details")
    void anonymousHealth_hidesComponentDetails() {
        ResponseEntity<String> response = restTemplate.getForEntity("/actuator/health", String.class);
        assertEquals(200, response.getStatusCode().value());
        assertTrue(response.getBody().contains("\"status\":\"UP\""));
        assertFalse(response.getBody().contains("\"db\""), "component names/details are for authorized callers only");
        assertFalse(response.getBody().contains("trainingTypeCatalog"));
    }

    @Test
    @DisplayName("GET /actuator/prometheus needs the scraper credential, then exposes the custom metrics")
    void prometheusEndpoint_requiresScraperCredential() {
        assertEquals(401, restTemplate.getForEntity("/actuator/prometheus", String.class).getStatusCode().value());
        assertEquals(401, restTemplate.withBasicAuth("scraper", "wrong-password")
                .getForEntity("/actuator/prometheus", String.class).getStatusCode().value());

        ResponseEntity<String> response = restTemplate.withBasicAuth("scraper", SCRAPER_PASSWORD)
                .getForEntity("/actuator/prometheus", String.class);
        assertTrue(response.getStatusCode().is2xxSuccessful());
        assertNotNull(response.getBody());
        //2 custom metrics in prometheus
        assertTrue(response.getBody().contains("gym_registrations_total"));
        assertTrue(response.getBody().contains("gym_authentication_attempts_total"));
    }

    @Test
    @DisplayName("GET /actuator/metrics is not anonymous either")
    void metricsEndpoint_isNotPublic() {
        assertEquals(401, restTemplate.getForEntity("/actuator/metrics", String.class).getStatusCode().value());
    }

    @Test
    @DisplayName("health needs no Authorization header, and the business /api endpoints still demand a bearer token")
    void actuatorEndpoints_doNotRequireBasicAuth() {
        ResponseEntity<String> health = restTemplate.getForEntity("/actuator/health", String.class);
        assertEquals(200, health.getStatusCode().value());

        //check if auth works at all
        ResponseEntity<String> trainee = restTemplate.getForEntity("/api/trainees/no-such-user", String.class);
        assertEquals(401, trainee.getStatusCode().value());
    }
}
