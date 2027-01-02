/**
 * Limits, velocity rules and review cases. Depends on nothing.
 *
 * <p>Types in this package form the module's public API. Everything else belongs in {@code
 * internal} sub-packages, which other modules cannot reach. The dependencies allowed here mirror
 * the module table in {@code docs/architecture.md} and are enforced by {@code ModularityTests}.
 */
@ApplicationModule(allowedDependencies = {})
package dev.ironledger.risk;

import org.springframework.modulith.ApplicationModule;
