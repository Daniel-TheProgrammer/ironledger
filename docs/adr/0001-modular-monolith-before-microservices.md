# 1. Modular monolith before microservices

- Status: Accepted
- Date: 2027-01-01

## Context

Ironledger's central promise is that money is never lost, duplicated or created. The cheapest way to
keep that promise is a single database transaction around each movement of money. Splitting money
movement across services replaces that transaction with sagas, compensation and reconciliation
between services, before there is any load or team structure that would justify the cost.

We still want boundaries that hold: modules that can be understood, tested and, if ever needed,
extracted on their own.

## Decision

Build one deployable application made of modules under `dev.ironledger`, one top-level package per
module. Each module:

- exposes a small public API in its base package and keeps everything else in `internal` packages;
- owns its tables and shares none;
- declares the modules it may depend on in its `package-info.java`.

Spring Modulith verifies those declarations in `ModularityTests` on every build. An undeclared
dependency, a cycle, or a reference to another module's internals fails the build.

## Consequences

- A transfer is one local transaction. There is no distributed transaction to get wrong.
- Boundaries are enforced by a test, so they do not erode quietly.
- Extraction remains possible. Webhook delivery is the planned first candidate (Phase 7), because it
  is I/O bound, talks to untrusted hosts and already communicates through events.
- One deployable means one scaling unit and one blast radius. We accept that until measurements say
  otherwise.

## Alternatives considered

- **Microservices from the start.** Rejected: the operational and consistency cost arrives on day
  one, the benefit only at a scale this system does not have.
- **A monolith without enforced boundaries.** Rejected: conventions that nothing checks do not
  survive deadlines.
