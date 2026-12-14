package com.gymcrm.security;

import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RequestMapping;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;

/**
 * Secure by default for FUTURE endpoints: every request handler must state who may call it, either with
 * {@code @PreAuthorize} (directly or through {@code @TraineeSelf}, {@code @TrainerSelf}, {@code @TrainingParticipant}
 * ...) or with an explicit {@code @PublicEndpoint}. A new controller method that forgets this fails the build instead
 * of silently shipping as "any authenticated user may call it".
 */
@AnalyzeClasses(packages = "com.gymcrm.controller", importOptions = ImportOption.DoNotIncludeTests.class)
class ControllerAuthorizationArchTest {

    @ArchTest
    static final ArchRule everyRequestHandlerDeclaresWhoMayCallIt =
            methods().that().areDeclaredInClassesThat().resideInAPackage("com.gymcrm.controller..")
                    .and().areMetaAnnotatedWith(RequestMapping.class)
                    .should(beProtectedOrExplicitlyPublic());

    private static ArchCondition<JavaMethod> beProtectedOrExplicitlyPublic() {
        return new ArchCondition<>("carry an authorization rule (@PreAuthorize or a meta-annotation of it) "
                + "or be marked @PublicEndpoint") {
            @Override
            public void check(JavaMethod method, ConditionEvents events) {
                boolean ruled = method.isAnnotatedWith(PreAuthorize.class)
                        || method.isMetaAnnotatedWith(PreAuthorize.class)
                        || method.isAnnotatedWith(PublicEndpoint.class);
                events.add(new SimpleConditionEvent(method, ruled,
                        method.getFullName() + (ruled ? " declares its access rule"
                                : " has NO authorization rule: add @PreAuthorize or an ownership annotation, "
                                + "or @PublicEndpoint if it is deliberately open")));
            }
        };
    }
}
