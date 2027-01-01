/**
 * Wallet-to-wallet transfers and their idempotency.
 *
 * <p>Types in this package form the module's public API. Everything else belongs in {@code
 * internal} sub-packages, which other modules cannot reach. The dependencies allowed here mirror
 * the module table in {@code docs/architecture.md} and are enforced by {@code ModularityTests}.
 */
@ApplicationModule(allowedDependencies = {"wallet", "ledger", "risk"})
package dev.ironledger.transfer;

import org.springframework.modulith.ApplicationModule;
