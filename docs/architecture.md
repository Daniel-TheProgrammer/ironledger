# Architecture

Ironledger is the backend of a small payments company. Customers hold wallets and send money.
Merchants accept payments, issue refunds and receive signed webhooks. Operators investigate fraud
and reconcile the books.

**The promise:** money is never lost, duplicated or created, even when requests race, clients
retry, the bank times out or the process is killed halfway.

## Shape

One deployable application, a modular monolith, so that every movement of money happens inside a
single PostgreSQL transaction. See [ADR 1](adr/0001-modular-monolith-before-microservices.md).

PostgreSQL is the only source of truth. Losing Redis or Kafka may slow or delay work, but can never
change a balance.

## Modules

Each module is one package under `dev.ironledger`. Its base package is its public API; everything
else lives in `internal` sub-packages. Modules share no tables.

| Module           | Owns                                            | May depend on              |
| ---------------- | ----------------------------------------------- | -------------------------- |
| `ledger`         | Accounts, journal entries, postings, balances   | nothing                    |
| `wallet`         | Customer wallets, statements, top-ups           | `ledger`                   |
| `transfer`       | Wallet-to-wallet transfers, idempotency         | `wallet`, `ledger`, `risk` |
| `payment`        | Payment state machine, refunds, bank client     | `merchant`, `ledger`, `risk` |
| `merchant`       | Merchant profiles, API keys, signing keys       | `ledger`                   |
| `webhook`        | Endpoints, signing, delivery attempts           | nothing (reacts to events) |
| `risk`           | Limits, velocity rules, review cases            | nothing                    |
| `reconciliation` | Bank files, matching, breaks                    | `ledger`, `payment` (read only) |
| `audit`          | Tamper-evident audit trail                      | nothing                    |
| `identity`       | Current-user and permission model               | nothing                    |

This table is not documentation that can drift. Each module declares its allowed dependencies in
its `package-info.java`, and `ModularityTests` fails the build on anything else.

## Rules the build enforces

| Rule                                                        | Enforced by                 |
| ----------------------------------------------------------- | --------------------------- |
| Modules depend only on what they declare; no cycles         | Spring Modulith, ArchUnit   |
| No `double` or `float` fields: money is `long` minor units  | ArchUnit                    |
| Constructor injection, SLF4J logging, specific exceptions   | ArchUnit                    |
| No compiler warnings                                        | `-Xlint:all -Werror`        |
| One code format                                             | Spotless, google-java-format |
| No in-memory database on the classpath                      | Maven Enforcer              |
| 90% branch coverage of `ledger` and `transfer`              | JaCoCo                      |

## Runtime

| Port | Purpose                            | Bound to                                 |
| ---- | ---------------------------------- | ---------------------------------------- |
| 8080 | API                                | loopback, until Phase 3 adds authentication |
| 9090 | Health and metrics (Actuator)      | loopback; internal only, in every phase  |

Configuration comes from the environment. Secrets come from files or Vault, never from Git, image
layers or command-line arguments.

## Ledger

Every movement of money is a journal entry with two or more postings. Within one entry, debits equal
credits in each currency. Nothing is ever edited: a mistake is corrected by a reversing entry.

| Piece                 | What it does                                                                         |
| --------------------- | ------------------------------------------------------------------------------------ |
| `Money`               | `long` minor units of one currency, with exact arithmetic                            |
| `NewJournalEntry`     | Cannot be constructed unless it balances                                             |
| `LedgerService`       | `post` and `reverse`, in the caller's transaction, under ordered balance-row locks    |
| `LedgerIntegrity`     | Checks the invariants; rebuilds stored balances from postings                        |
| Deferred trigger      | Rejects an unbalanced entry at commit, even if the Java checks are bypassed          |
| Database grants       | The application role can insert history and cannot update or delete it               |

A balance is stored on its account's normal side: credits increase a wallet, which is a liability,
and debits increase the bank settlement account, which is an asset. See
[ADR 3](adr/0003-stored-balances-beside-immutable-postings.md) and
[ADR 6](adr/0006-separate-roles-and-a-migration-step.md).

One limit is deliberate for now: every posting updates its accounts' balances synchronously, system
accounts included. Busy system accounts will serialize postings, and Phase 7 measures and removes
that bottleneck.

## Delivery phases

| Phase                       | Result                                                   | Release |
| --------------------------- | -------------------------------------------------------- | ------- |
| 0. Foundation               | Secure repository, pipeline and empty running application | v0.1    |
| 1. Ledger core              | Double-entry ledger guarded by the database               | v0.2    |
| 2. Safe transfers           | Concurrent, idempotent money movement                     | v0.3    |
| 3. Identity and security    | Login, signing, encryption, audit                         | v0.4    |
| 4. Payments                 | State machine against an unreliable bank                  | v0.5    |
| 5. Events and webhooks      | Reliable outbox and safe callbacks                        | v0.6    |
| 6. Risk and reconciliation  | Fraud rules and proof that the books match                | v0.7    |
| 7. Production readiness     | Kubernetes, performance, penetration test                 | v1.0    |

A phase ends with a tagged release and a working system. The next one does not start until every
exit check of the current one passes.
