# Architecture decision records

A decision record captures one significant choice: the situation, the decision, what follows from
it and what was rejected. Records are numbered and never rewritten. A decision that changes gets a
new record that supersedes the old one.

| #                                                           | Decision                                              | Status   |
| ----------------------------------------------------------- | ----------------------------------------------------- | -------- |
| [1](0001-modular-monolith-before-microservices.md)          | Modular monolith before microservices                 | Accepted |
| [2](0002-pessimistic-ordered-locking-for-transfers.md)      | Pessimistic ordered locking for transfers             | Accepted |
| [3](0003-stored-balances-beside-immutable-postings.md)      | Stored balances beside immutable postings             | Accepted |
| [4](0004-transactional-outbox.md)                           | Transactional outbox instead of publishing directly   | Accepted |
| [5](0005-ed25519-request-signatures-for-merchants.md)       | Ed25519 request signatures for merchants              | Accepted |
| [6](0006-separate-roles-and-a-migration-step.md)            | Separate database roles, and migrations as their own step | Accepted |

## Writing a new record

Copy the structure of an existing record: **Status**, **Context**, **Decision**, **Consequences**,
**Alternatives considered**. Keep it to one page. Propose it in the pull request that implements the
decision.
