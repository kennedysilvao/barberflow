package br.com.barberflow;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import br.com.barberflow.shared.persistence.GlobalEntity;
import br.com.barberflow.shared.persistence.TenantScopedEntity;
import br.com.barberflow.shared.tenancy.SystemAccess;
import br.com.barberflow.shared.tenancy.TenantTransactions;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import jakarta.persistence.Entity;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.web.bind.annotation.RestController;

/** Regras estruturais que protegem o isolamento multi-tenant e a organização em módulos. */
class ArchitectureTest {

    private static JavaClasses classes;

    @BeforeAll
    static void importClasses() {
        classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("br.com.barberflow");
    }

    @Test
    void everyEntityIsTenantScopedOrExplicitlyGlobal() {
        classes().that().areAnnotatedWith(Entity.class)
                .should().beAssignableTo(TenantScopedEntity.class)
                .orShould().beAnnotatedWith(GlobalEntity.class)
                .because("toda entidade de barbearia precisa do filtro automático de tenant")
                .check(classes);
    }

    @Test
    void onlyAnnotatedClassesMayRunWithoutTenantFilter() {
        noClasses().that().areNotAnnotatedWith(SystemAccess.class)
                .and().doNotHaveFullyQualifiedName(TenantTransactions.class.getName())
                .should().callMethod(TenantTransactions.class, "inSystem", java.util.function.Supplier.class)
                .because("acesso sem filtro de tenant precisa ser explícito e justificado com @SystemAccess")
                .check(classes);
    }

    @Test
    void repositoriesDoNotUseNativeQueries() {
        noMethods().that().areAnnotatedWith(Query.class)
                .should(new ArchCondition<>("use native SQL") {
                    @Override
                    public void check(JavaMethod method, ConditionEvents events) {
                        boolean nativeQuery = method.getAnnotationOfType(Query.class).nativeQuery();
                        if (nativeQuery) {
                            events.add(SimpleConditionEvent.satisfied(method, method.getFullName() + " usa nativeQuery"));
                        }
                    }
                })
                .because("SQL nativo não passa pelo filtro de tenant do Hibernate")
                .check(classes);
    }

    @Test
    void controllersDoNotAccessRepositoriesDirectly() {
        noClasses().that().areAnnotatedWith(RestController.class)
                .should().dependOnClassesThat().areAssignableTo(Repository.class)
                .because("regras de negócio e acesso a dados ficam nos serviços")
                .check(classes);
    }

    @Test
    void sharedKernelDoesNotDependOnDomainModules() {
        noClasses().that().resideInAPackage("br.com.barberflow.shared..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "br.com.barberflow.auth..", "br.com.barberflow.tenant..",
                        "br.com.barberflow.user..", "br.com.barberflow.audit..",
                        "br.com.barberflow.barber..", "br.com.barberflow.catalog..",
                        "br.com.barberflow.schedule..", "br.com.barberflow.team..",
                        "br.com.barberflow.media..", "br.com.barberflow.customer..",
                        "br.com.barberflow.appointment..", "br.com.barberflow.booking..",
                        "br.com.barberflow.whatsapp..", "br.com.barberflow.notification..",
                        "br.com.barberflow.dashboard..", "br.com.barberflow.subscription..",
                        "br.com.barberflow.platform..", "br.com.barberflow.privacy..")
                .check(classes);
    }

    @Test
    void modulesAreFreeOfCycles() {
        slices().matching("br.com.barberflow.(*)..")
                .should().beFreeOfCycles()
                .check(classes);
    }
}
