package com.gymcrm.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a request handler as deliberately reachable without a token. It must be mirrored by a {@code permitAll()}
 * rule in {@code SecurityConfig}. Purely declarative: it exists so that "no authorization annotation" is an explicit,
 * reviewable decision, which {@code ControllerAuthorizationArchTest} enforces for every handler.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface PublicEndpoint {
}
