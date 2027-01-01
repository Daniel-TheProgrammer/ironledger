# 4. Transactional outbox instead of publishing directly

- Status: Accepted
- Date: 2027-01-01

## Context

When a transfer or payment commits, other parts of the system need to know: webhooks, risk,
reconciliation. Publishing to Kafka from inside the request has no safe ordering. Publish before the
commit and a rollback leaves an event for something that never happened. Publish after the commit
and a crash in between loses the event.

## Decision

Write the event to an `outbox_event` table in the same transaction as the business change. A relay
claims unpublished rows with `FOR UPDATE SKIP LOCKED`, publishes them to Kafka, and marks them
published.

- Delivery is at least once. Consumers record the event ID in the same transaction as their own
  work, so a duplicate has no effect.
- Events are keyed by aggregate ID and carry the aggregate version, because several relay workers
  may publish out of order.
- Trace context is stored with the event so a trace survives the asynchronous hop.

## Consequences

- An event exists if and only if its business change committed.
- Kafka being down delays events and never blocks or changes money movement. PostgreSQL stays the
  only source of truth.
- Events arrive slightly later than a direct publish would deliver them. The objective is 99% within
  five seconds.
- The outbox table needs monitoring (age of the oldest unpublished row) and pruning.

## Alternatives considered

- **Publish directly after commit.** Loses events on a crash between commit and publish.
- **Change data capture (Debezium).** Sound, and removes the relay, at the price of another piece of
  infrastructure to run. Worth revisiting if the relay becomes a bottleneck.
