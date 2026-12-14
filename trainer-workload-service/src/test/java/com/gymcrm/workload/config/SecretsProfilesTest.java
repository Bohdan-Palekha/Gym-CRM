package com.gymcrm.workload.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("inter-service secret per profile")
class SecretsProfilesTest {

    private static Properties load(String name) throws IOException {
        try (InputStream in = SecretsProfilesTest.class.getClassLoader().getResourceAsStream(name)) {
            assertNotNull(in, name + " must be on the classpath");
            Properties props = new Properties();
            props.load(in);
            return props;
        }
    }

    @Test
    @DisplayName("stg and prod require INTERNAL_JWT_SECRET with no default: a missing variable fails startup")
    void stgAndProd_haveNoDefault() throws IOException {
        for (String profile : new String[]{"stg", "prod"}) {
            assertEquals("${INTERNAL_JWT_SECRET}",
                    load("application-" + profile + ".properties").getProperty("security.jwt.inter-service.secret"),
                    profile);
        }
    }

    @Test
    @DisplayName("local and dev keep a demo default that stays overridable")
    void localAndDev_keepOverridableDemoDefault() throws IOException {
        for (String profile : new String[]{"local", "dev"}) {
            String secret = load("application-" + profile + ".properties").getProperty("security.jwt.inter-service.secret");
            assertNotNull(secret, profile);
            assertTrue(secret.startsWith("${INTERNAL_JWT_SECRET:"), profile);
        }
    }

    @Test
    @DisplayName("the base file applies to every profile, so it must not carry a default secret")
    void baseFile_hasNoDefault() throws IOException {
        //read from the module directory: the test classpath has its own application.properties that shadows it
        String base = Files.readString(Path.of("src/main/resources/application.properties"));
        assertTrue(base.lines().noneMatch(l -> l.startsWith("security.jwt.inter-service.secret=")));
    }
}
