package com.gymcrm.security;

import org.springframework.security.access.prepost.PreAuthorize;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * A training may only be scheduled by one of its two participants. The handler method must declare a request
 * parameter named {@code request} exposing {@code traineeUsername()} and {@code trainerUsername()}.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@PreAuthorize("#request.traineeUsername() == authentication.name or #request.trainerUsername() == authentication.name")
public @interface TrainingParticipant {
}
