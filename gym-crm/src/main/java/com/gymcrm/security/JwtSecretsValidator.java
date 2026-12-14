package com.gymcrm.security;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/**
 * Fails application startup when a JWT signing secret is unusable.
 * <ul>
 *   <li>always: at least 32 bytes (HS256 needs a 256-bit key; otherwise the failure only surfaces at the first login)</li>
 *   <li>whenever a profile other than {@code local}/{@code dev}/{@code test} is active (stg, prod, anything custom):
 *       the secret must not be one of the demo values shipped in the repository, {@code .env.example} and
 *       {@code docker-compose.yml}. A deployment that forgot to inject a real secret would otherwise run with a
 *       publicly known signing key, which lets anyone forge tokens.</li>
 * </ul>
 * Secret values are never logged or included in the exception message.
 */
@Slf4j
@Component
public class JwtSecretsValidator implements InitializingBean {

    static final int MIN_SECRET_BYTES = 32;

    //substrings of every placeholder secret that ships with the repo
    private static final List<String> PLACEHOLDER_MARKERS = List.of(
            "change-me", "do-not-reuse", "do-not-use", "demo-", "dev-environment-only", "local-dev-only", "test-only");

    private static final Profiles NON_PRODUCTION_PROFILES = Profiles.of("local", "dev", "test");

    private final Environment environment;
    private final String userTokenSecret;
    private final String serviceTokenSecret;

    public JwtSecretsValidator(Environment environment,
                               @Value("${security.jwt.secret:}") String userTokenSecret,
                               @Value("${security.jwt.inter-service.secret:}") String serviceTokenSecret) {
        this.environment = environment;
        this.userTokenSecret = userTokenSecret;
        this.serviceTokenSecret = serviceTokenSecret;
    }

    @Override
    public void afterPropertiesSet() {
        boolean strict = environment.getActiveProfiles().length > 0
                && !environment.acceptsProfiles(NON_PRODUCTION_PROFILES);
        validate("security.jwt.secret", userTokenSecret, strict);
        validate("security.jwt.inter-service.secret", serviceTokenSecret, strict);
        log.info("JWT secrets validated (strict placeholder check: {})", strict);
    }

    private static void validate(String property, String secret, boolean strict) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException(property + " is not configured");
        }
        if (secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(property + " must be at least " + MIN_SECRET_BYTES + " bytes long");
        }
        if (strict) {
            String lower = secret.toLowerCase(Locale.ROOT);
            for (String marker : PLACEHOLDER_MARKERS) {
                if (lower.contains(marker)) {
                    throw new IllegalStateException(property
                            + " still holds a demo/placeholder value; inject a real secret for this profile");
                }
            }
        }
    }
}
