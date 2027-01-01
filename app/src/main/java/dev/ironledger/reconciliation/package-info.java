/**
 * Bank files, matching and breaks. Reads the ledger and payments, and changes neither.
 *
 * <p>Types in this package form the module's public API. Everything else belongs in {@code
 * internal} sub-packages, which other modules cannot reach. The dependencies allowed here mirror
 * the module table in {@code docs/architecture.md} and are enforced by {@code ModularityTests}.
 */
@ApplicationModule(allowedDependencies = {"ledger", "payment"})
package dev.ironledger.reconciliation;

import org.springframework.modulith.ApplicationModule;
