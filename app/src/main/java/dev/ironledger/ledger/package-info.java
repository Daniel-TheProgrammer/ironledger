/**
 * Double-entry ledger: accounts, journal entries, postings and balances. Depends on nothing.
 *
 * <p>Types in this package form the module's public API. Everything else belongs in {@code
 * internal} sub-packages, which other modules cannot reach. The dependencies allowed here mirror
 * the module table in {@code docs/architecture.md} and are enforced by {@code ModularityTests}.
 */
@ApplicationModule(allowedDependencies = {})
package dev.ironledger.ledger;

import org.springframework.modulith.ApplicationModule;
