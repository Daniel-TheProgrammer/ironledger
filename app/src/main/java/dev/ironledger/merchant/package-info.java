/**
 * Merchant profiles, API keys and request-signing keys.
 *
 * <p>Types in this package form the module's public API. Everything else belongs in {@code
 * internal} sub-packages, which other modules cannot reach. The dependencies allowed here mirror
 * the module table in {@code docs/architecture.md} and are enforced by {@code ModularityTests}.
 */
@ApplicationModule(allowedDependencies = {"ledger"})
package dev.ironledger.merchant;

import org.springframework.modulith.ApplicationModule;
