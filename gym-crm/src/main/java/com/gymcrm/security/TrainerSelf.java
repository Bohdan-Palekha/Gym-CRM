package com.gymcrm.security;

import org.springframework.security.access.prepost.PreAuthorize;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Trainer counterpart of {@link TraineeSelf}: the caller must be a trainer AND be the account named by the
 * {@code {username}} path variable.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@PreAuthorize("hasRole('TRAINER') and #username == authentication.name")
public @interface TrainerSelf {
}
