package com.gymcrm.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Environment profile properties (task 5)")
class EnvironmentProfilesTest {

    private static Properties load(String resourceName) throws IOException {
        Properties props = new Properties();
        try (InputStream in = EnvironmentProfilesTest.class.getClassLoader()
                .getResourceAsStream(resourceName)) {
            assertNotNull(in, resourceName + " must be on the classpath");
            props.load(in);
        }
        return props;
    }

    @Test
    @DisplayName("local profile uses a zero-setup embedded H2 database")
    void local_usesEmbeddedH2() throws IOException {
        Properties props = load("application-local.properties");
        assertEquals("org.h2.Driver", props.getProperty("spring.datasource.driver-class-name"));
        assertTrue(props.getProperty("spring.datasource.url").startsWith("jdbc:h2:mem:"));
        assertEquals("create-drop", props.getProperty("spring.jpa.hibernate.ddl-auto"));
        assertEquals("false", props.getProperty("spring.flyway.enabled"), "migrations are MySQL-flavoured, H2 uses hibernate ddl");
    }

    @Test
    @DisplayName("dev profile targets MySQL; Flyway owns the schema and hibernate only validates it")
    void dev_usesMySqlWithFlywayManagedSchema() throws IOException {
        Properties props = load("application-dev.properties");
        assertEquals("com.mysql.cj.jdbc.Driver", props.getProperty("spring.datasource.driver-class-name"));
        assertEquals("validate", props.getProperty("spring.jpa.hibernate.ddl-auto"),
                "hbm2ddl=update drifts from what stg/prod run: schema changes go through Flyway migrations");
        assertNotEquals("false", props.getProperty("spring.flyway.enabled"));
    }

    @Test
    @DisplayName("stg and prod validate the schema instead of auto-altering a shared database")
    void stgAndProd_validateSchemaInsteadOfUpdating() throws IOException {
        Properties stg = load("application-stg.properties");
        Properties prod = load("application-prod.properties");
        assertEquals("validate", stg.getProperty("spring.jpa.hibernate.ddl-auto"));
        assertEquals("validate", prod.getProperty("spring.jpa.hibernate.ddl-auto"));
    }

    @Test
    @DisplayName("stg and prod externalize DB credentials rather than hardcoding them")
    void stgAndProd_externalizeCredentials() throws IOException {
        Properties stg = load("application-stg.properties");
        Properties prod = load("application-prod.properties");
        assertTrue(stg.getProperty("spring.datasource.password").startsWith("${DB_PASSWORD"));
        assertTrue(prod.getProperty("spring.datasource.password").startsWith("${DB_PASSWORD"));
        assertTrue(prod.getProperty("spring.datasource.url").startsWith("${DB_URL"));
    }

    @Test
    @DisplayName("security task 8 — stg and prod require an externally supplied JWT secret, with no insecure fallback")
    void stgAndProd_requireExternalJwtSecretWithNoDefault() throws IOException {
        Properties stg = load("application-stg.properties");
        Properties prod = load("application-prod.properties");
        assertEquals("${JWT_SECRET}", stg.getProperty("security.jwt.secret"),
                "must have no default value, so a missing env var fails startup rather than signing with a known secret");
        assertEquals("${JWT_SECRET}", prod.getProperty("security.jwt.secret"));
    }

    @Test
    @DisplayName("local and dev provide a JWT secret out of the box, still overridable via JWT_SECRET")
    void localAndDev_provideDevFriendlyJwtSecretDefault() throws IOException {
        for (String profile : new String[]{"local", "dev"}) {
            Properties props = load("application-" + profile + ".properties");
            String secret = props.getProperty("security.jwt.secret");
            assertNotNull(secret, profile + " must declare a JWT secret");
            assertTrue(secret.startsWith("${JWT_SECRET:"), profile + " default must still be overridable via JWT_SECRET");
        }
    }

    @Test
    @DisplayName("every environment declares its own datasource url and schema strategy (the dialect is auto-detected)")
    void everyProfile_declaresDatasourceAndSchemaStrategy() throws IOException {
        for (String profile : new String[]{"local", "dev", "stg", "prod"}) {
            Properties props = load("application-" + profile + ".properties");
            assertNotNull(props.getProperty("spring.datasource.url"),
                    profile + " must declare a datasource url");
            assertNotNull(props.getProperty("spring.jpa.hibernate.ddl-auto"),
                    profile + " must declare how its schema is managed");
            assertNull(props.getProperty("hibernate.dialect"), "explicit dialects are unnecessary and drift-prone");
            assertNull(props.getProperty("spring.jpa.properties.hibernate.dialect"));
        }
    }

    @Test
    @DisplayName("inter-service secret: required in stg/prod, demo default only in local/dev, never in the base file")
    void interServiceSecret_hasNoDefaultOutsideLocalAndDev() throws IOException {
        assertEquals("${INTERNAL_JWT_SECRET}", load("application-stg.properties").getProperty("security.jwt.inter-service.secret"));
        assertEquals("${INTERNAL_JWT_SECRET}", load("application-prod.properties").getProperty("security.jwt.inter-service.secret"));
        for (String profile : new String[]{"local", "dev"}) {
            String secret = load("application-" + profile + ".properties").getProperty("security.jwt.inter-service.secret");
            assertNotNull(secret, profile + " must declare the inter-service secret");
            assertTrue(secret.startsWith("${INTERNAL_JWT_SECRET:"), profile + " default must stay overridable");
        }
        //the base file applies to EVERY profile, so a demo default there would silently reach prod
        //(read from the module directory: the test classpath has its own application.properties that shadows it)
        String base = Files.readString(Path.of("src/main/resources/application.properties"));
        assertTrue(base.lines().noneMatch(l -> l.startsWith("security.jwt.inter-service.secret=")),
                "application.properties must not define a default inter-service secret");
    }

    @Test
    @DisplayName("actuator: details only for authorized callers, scraper account fails closed without a password")
    void actuator_isNotWideOpenByDefault() throws IOException {
        String base = Files.readString(Path.of("src/main/resources/application.properties"));
        assertTrue(base.lines().anyMatch(l -> l.equals("management.endpoint.health.show-details=when-authorized")));
        assertTrue(base.lines().anyMatch(l -> l.equals("gym.actuator.password=${ACTUATOR_PASSWORD:}")),
                "base must default to a BLANK password (deny), never to a usable one");
    }
}
