package com.gymcrm.workload.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("JwtSecretsValidator")
class JwtSecretsValidatorTest {

    private static final String STRONG_B = "Zt9Fq2LmX6cVb1NwY8aRk4SdPo7HuJ3e";
    private static final String DEMO = "demo-shared-inter-service-secret-CHANGE-ME-0123456789";

    private static JwtSecretsValidator validator(String profile, String serviceSecret) {
        MockEnvironment env = new MockEnvironment();
        if (profile != null) {
            env.setActiveProfiles(profile);
        }
        return new JwtSecretsValidator(env, serviceSecret);
    }

    @Test
    @DisplayName("prod with a strong secret starts")
    void prod_withStrongSecrets_passes() {
        assertDoesNotThrow(() -> validator("prod", STRONG_B).afterPropertiesSet());
    }

    @Test
    @DisplayName("prod rejects the demo inter-service secret shipped with the repository")
    void prod_withDemoServiceSecret_failsFast() {
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> validator("prod", DEMO).afterPropertiesSet());
        assertTrue(ex.getMessage().contains("security.jwt.inter-service.secret"));
        assertFalse(ex.getMessage().contains(DEMO), "the secret itself must never be echoed");
    }

    @Test
    @DisplayName("stg and any custom profile are strict too")
    void stgAndCustomProfiles_areStrict() {
        assertThrows(IllegalStateException.class,
                () -> validator("stg", "dev-environment-only-jwt-signing-secret-do-not-reuse-0123456789")
                        .afterPropertiesSet());
        assertThrows(IllegalStateException.class,
                () -> validator("k8s", DEMO).afterPropertiesSet());
    }

    @Test
    @DisplayName("local, dev and test profiles may keep demo secrets")
    void nonProductionProfiles_acceptDemoSecrets() {
        for (String profile : new String[]{"local", "dev", "test", null}) {
            assertDoesNotThrow(() -> validator(profile, DEMO).afterPropertiesSet(), "profile=" + profile);
        }
    }

    @Test
    @DisplayName("a secret shorter than 32 bytes is rejected in every profile")
    void shortSecret_isRejectedEverywhere() {
        assertThrows(IllegalStateException.class,
                () -> validator("local", "too-short").afterPropertiesSet());
    }

    @Test
    @DisplayName("a missing or blank secret is rejected")
    void blankSecret_isRejected() {
        assertThrows(IllegalStateException.class, () -> validator("dev", "").afterPropertiesSet());
        assertThrows(IllegalStateException.class, () -> validator("dev", "  ").afterPropertiesSet());
    }
}
