package dev.ironledger;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModule;
import org.springframework.modulith.core.ApplicationModules;

/**
 * Keeps the modular monolith modular. A dependency that a module does not declare, a cycle, or a
 * reference to another module's {@code internal} package fails the build.
 */
class ModularityTests {

  private final ApplicationModules modules = ApplicationModules.of(IronledgerApplication.class);

  @Test
  void modulesRespectTheirDeclaredBoundaries() {
    modules.verify();
  }

  @Test
  void theModuleSetMatchesTheDocumentedArchitecture() {
    assertThat(modules.stream().map(ApplicationModule::getIdentifier).map(Object::toString))
        .containsExactlyInAnyOrder(
            "ledger",
            "wallet",
            "transfer",
            "payment",
            "merchant",
            "webhook",
            "risk",
            "reconciliation",
            "audit",
            "identity");
  }
}
