package com.helpdesk.architecture;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import jakarta.persistence.Entity;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ArchitectureRulesTest {

    private static final JavaClasses CLASSES = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.helpdesk");

    @Test
    void controllersDoNotDependOnRepositories() {
        noClasses().that().resideInAPackage("com.helpdesk..controller..")
                .should().dependOnClassesThat().resideInAPackage("com.helpdesk..repository..")
                .check(CLASSES);
    }

    @Test
    void controllersDoNotExposeEntities() {
        methods().that().areDeclaredInClassesThat().resideInAPackage("com.helpdesk..controller..")
                .and().arePublic()
                .should(notUseJpaEntitiesInSignature())
                .check(CLASSES);
    }

    @Test
    void packagesAreFreeOfCyclesExceptDocumented() {
        slices().matching("com.helpdesk.(*).(*)..")
                .should().beFreeOfCycles()
                // [Решение] Ф9: допущение - routing обращается к ticket (обратная связь маршрутизации)
                .ignoreDependency(resideInAPackage("com.helpdesk.routing.."), resideInAPackage("com.helpdesk.ticket.."))
                // [Решение] Ф9: допущение - деактивация пользователя снимает его с заявок через ticket.service
                .ignoreDependency(resideInAPackage("com.helpdesk.user.service.."), resideInAPackage("com.helpdesk.ticket.service.."))
                // [Решение] Ф9: допущение - JwtAuthenticationFilter использует JwtService (внутри модуля auth); AuthUser - общий принципал сервисов
                .ignoreDependency(resideInAPackage("com.helpdesk.auth.security.."), resideInAPackage("com.helpdesk.auth.service.."))
                .check(CLASSES);
    }

    private static ArchCondition<JavaMethod> notUseJpaEntitiesInSignature() {
        return new ArchCondition<JavaMethod>("не использовать JPA-сущности в сигнатуре") {
            @Override
            public void check(JavaMethod method, ConditionEvents events) {
                Set<JavaClass> involved = new HashSet<>(method.getReturnType().getAllInvolvedRawTypes());
                method.getParameterTypes().forEach(type -> involved.addAll(type.getAllInvolvedRawTypes()));
                involved.stream()
                        .filter(type -> type.isAnnotatedWith(Entity.class))
                        .forEach(type -> events.add(SimpleConditionEvent.violated(method,
                                method.getFullName() + " использует сущность " + type.getName())));
            }
        };
    }
}
