/**
 * Webhook endpoints, payload signing and delivery attempts. Reacts to published events only.
 *
 * <p>Types in this package form the module's public API. Everything else belongs in {@code
 * internal} sub-packages, which other modules cannot reach. The dependencies allowed here mirror
 * the module table in {@code docs/architecture.md} and are enforced by {@code ModularityTests}.
 */
@ApplicationModule(allowedDependencies = {})
package dev.ironledger.webhook;

import org.springframework.modulith.ApplicationModule;
