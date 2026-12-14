package com.gymcrm.security;

import org.springframework.security.access.prepost.PreAuthorize;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Object-level authorization (OWASP API1, BOLA): the caller must be a trainee AND be the account named by the
 * {@code {username}} path variable.
 * <p>
 * The comparison runs before any repository lookup, so the answer is the same 403 whether or not the other
 * account exists: no username enumeration through 403-vs-404 differences. The handler method must declare a
 * parameter named {@code username} (parameter names are retained: {@code -parameters} is enabled).
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@PreAuthorize("hasRole('TRAINEE') and #username == authentication.name")
public @interface TraineeSelf {
}
