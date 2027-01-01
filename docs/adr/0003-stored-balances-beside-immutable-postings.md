# 3. Stored balances beside immutable postings

- Status: Accepted
- Date: 2027-01-01

## Context

The ledger is a list of journal entries, each with two or more postings whose debits equal their
credits per currency. An account's balance is, by definition, the sum of its postings.

Computing that sum on every read and every funds check grows with the account's history, and a funds
check needs something to lock.

## Decision

Keep both:

- `posting` is the source of truth. It is append-only: the application's database role has `INSERT`
  and `SELECT` on it and nothing else. A mistake is corrected by a new reversing entry.
- `account_balance` stores the current balance per account. It is updated in the same transaction
  that inserts the postings, and it is the row a transfer locks.

The stored balance is derived data. It can be rebuilt from postings at any time, and an invariant
check compares the two after every concurrency, failure and load test.

## Consequences

- Reads and funds checks are constant time.
- There is one obvious row to lock per account.
- Two representations can disagree. The rebuild and the invariant check exist so that a disagreement
  is detected, and postings win.
- History cannot be edited by the application, even through SQL injection, because the grant is not
  there.

## Alternatives considered

- **Sum postings on demand.** Always correct, increasingly slow, and leaves nothing natural to lock.
- **Balance only, postings as a log.** Fast, but then the number that matters has no independent
  proof.
