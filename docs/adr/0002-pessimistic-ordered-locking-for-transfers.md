# 2. Pessimistic ordered locking for transfers

- Status: Accepted. To be confirmed by measurement in Phase 2.
- Date: 2027-01-01

## Context

Two transfers that touch the same wallet must not both spend the same funds. Under concurrency the
check "is there enough money?" and the update "take the money" have to be atomic per account.

PostgreSQL offers three ways to get there: explicit row locks, optimistic version checks with retry,
and `SERIALIZABLE` isolation with retry.

## Decision

A transfer runs in one transaction at `READ COMMITTED` and takes explicit row locks:

1. `SELECT ... FOR UPDATE` on the balance rows of both accounts, **ordered by account ID**.
2. Re-check account status and available funds while holding the locks.
3. Insert the journal entry and postings, update the balances, commit.

Locking in one global order means a transfer from A to B and a transfer from B to A queue behind
each other instead of deadlocking. A bounded retry covers any deadlock that still occurs.

The balance floor is also a `CHECK` constraint in the database, so a bug in the locking code cannot
overdraw an account.

## Consequences

- Contended wallets queue; they do not fail. Clients see latency, not errors.
- Behaviour under contention is predictable and easy to reason about in review.
- Accounts that every payment touches (fees, settlement) would serialize the platform if locked this
  way. They skip the synchronous balance update, and a background job folds their postings into
  snapshots. Phase 7 measures the difference.

## Alternatives considered

- **Optimistic locking.** No lock waits, but a hot wallet turns into a retry storm, and every caller
  needs retry logic.
- **`SERIALIZABLE`.** The simplest code, but serialization failures appear at commit, anywhere, and
  throughput on hot rows degrades sharply.

Phase 2 benchmarks all three and records the numbers here.
