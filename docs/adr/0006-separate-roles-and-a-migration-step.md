# 6. Separate database roles, and migrations as their own step

- Status: Accepted
- Date: 2027-01-02

## Context

Ledger history must not change. The application checks that in Java, but the application is also
the most exposed part of the system: a SQL injection or a stolen connection string gives an attacker
whatever the application's database role is allowed to do.

Schema migrations need far more than that. They create, alter and drop tables, so whoever runs them
can rewrite anything.

## Decision

Three database roles, each with one job:

| Role                  | Used by                         | Can do                                                    |
| --------------------- | ------------------------------- | --------------------------------------------------------- |
| `postgres`            | First start of the database     | Creates the other two roles, then is not used again       |
| `ironledger_migrator` | The migration step              | Owns the database and every table                         |
| `ironledger_app`      | The running application         | `SELECT` and `INSERT` on ledger history, `UPDATE` only on stored balances and account status |

The running application never holds the migrator's password. Flyway is disabled in it. Migrations
run as a separate, short-lived process: the same image, started with Flyway on, no web server and
the migrator's credentials. It exits before the application starts.

The grants are part of the migrations, so they are versioned and reviewed with the tables they
protect. The roles are created by one script, `deploy/postgres/init/10-roles.sql`, which the Compose
stack and the integration tests both use.

## Consequences

- An attacker who fully controls the application's database session still cannot update, delete or
  truncate a posting, disable the balance trigger or change the schema. `LedgerPrivilegesIT` proves
  each of those against the real role.
- The stored balances stay writable by the application, because posting must update them. They are
  derived data: the invariant checker detects a wrong balance and the rebuild restores it from
  postings.
- Deployment has one more step, and it must finish before the application starts.
- Tests run as the application role too, so a statement that needs a missing grant fails in CI
  rather than in production.

## Alternatives considered

- **One role for everything.** Simplest, and it makes the append-only rule a convention that one
  bug can break.
- **Flyway inside the running application with a second set of credentials.** Convenient, but then
  the owner's password sits in the memory and configuration of the exposed process for its whole
  life.
- **Triggers that reject `UPDATE` and `DELETE`.** The table owner can disable a trigger, and
  `TRUNCATE` needs a separate one. Privileges are checked before any of that and cannot be switched
  off by the role they bind. Such triggers may still be added later as a second layer.
