# Threat model

This is a living document. It is reviewed at the end of every phase, and whenever a change adds an
actor, a trust boundary or a new kind of data.

## Assumptions

The design assumes the worst about three things:

1. **Credentials leak.** Tokens, API keys and database passwords will eventually be seen by someone
   who should not see them.
2. **Internal networks are hostile.** Being "inside" grants nothing.
3. **Application code has bugs.** Including the security code.

So every important risk must meet more than one control, and at least one of them must sit outside
the code that could be wrong, typically in the database or the pipeline.

## What we protect

| Asset               | Why it matters                                                       |
| ------------------- | -------------------------------------------------------------------- |
| Ledger integrity    | The books must balance, and history must not change.                 |
| Customer funds      | A balance must never be spent twice or moved without its owner.      |
| Personal data       | Names, emails and transaction history.                               |
| Credentials and keys | API keys, signing keys, webhook secrets, encryption keys.           |
| The delivery pipeline | Whoever controls the build controls everything above.             |

## Actors and trust boundaries

| Actor      | Authenticates with                       | Trusted to                                   |
| ---------- | ---------------------------------------- | -------------------------------------------- |
| Customer   | OpenID Connect with MFA                  | Act on their own wallets only                |
| Merchant   | API key plus Ed25519 request signature   | Act on their own payments only               |
| Operator   | OpenID Connect with a passkey            | Propose or approve, never both, never on their own accounts |
| Auditor    | OpenID Connect with MFA                  | Read, change nothing                         |
| Anonymous  | Nothing                                  | Nothing                                      |

Boundaries a request crosses: internet → edge → application → PostgreSQL, Kafka, Redis, Vault, and
outbound to the bank and to merchant-chosen webhook URLs. The outbound webhook call is the one
place where an outsider picks where our server connects, and it is treated accordingly.

## Threats and controls

| Threat                       | Example                                         | Main controls                                                              | Phase | Status  |
| ---------------------------- | ----------------------------------------------- | -------------------------------------------------------------------------- | ----- | ------- |
| Supply chain                 | A hijacked dependency or CI action              | Pinned SHAs and digests, scanning, SBOM, signed images                     | 0     | In place |
| Ledger tampering             | A stolen app credential edits history           | Insert-only database grants (in place), hash-chained audit trail (Phase 3) | 1, 3  | Partly  |
| Race abuse                   | 100 parallel withdrawals of one balance         | Ordered row locks, database balance floor                                  | 2     | Planned |
| Broken object access         | Customer A reads B's wallet by changing an ID   | Ownership check in the service, row-level security, generated access tests | 3     | Planned |
| Replay                       | A captured payment request is sent again        | Signature with timestamp and nonce, idempotency key                        | 3     | Planned |
| Token theft                  | A stolen bearer token is used elsewhere         | 5-minute tokens, DPoP binding, step-up for large transfers                 | 3     | Planned |
| Insider fraud                | An operator credits their own wallet            | Two-person approval, audit chain, own-account block                        | 3     | Planned |
| Data leak                    | Personal data in logs or backups                | Field encryption, allow-list logging                                       | 3     | Planned |
| Abuse, credential stuffing   | Scripted login or card testing                  | Rate limits, Keycloak brute-force protection, velocity rules               | 3, 6  | Planned |
| Server-side request forgery  | A webhook URL points at cloud metadata          | Address filtering, IP pinning, egress proxy                                | 5     | Planned |

## Phase 0: what exists and what it is exposed to

There is no business functionality yet. The attack surface is the repository, the pipeline and an
application that serves a health endpoint.

| Risk                                              | Control                                                                                          |
| ------------------------------------------------- | ------------------------------------------------------------------------------------------------ |
| A secret is committed                             | Gitleaks scans every commit in CI; push protection; no credential in the repository, not even a development one |
| A GitHub Action is hijacked through a moved tag   | Every action is pinned to a full commit SHA; Dependabot proposes updates                          |
| A workflow token is abused                        | `contents: read` by default; each job adds only what it needs; checkout does not persist credentials |
| A pull request from a fork steals secrets         | Only `pull_request` triggers, never `pull_request_target`; PR jobs have no secrets                |
| A vulnerable or malicious dependency is added     | Dependency review on pull requests; Trivy on the image; CodeQL on the code                        |
| A base image changes under its tag                | Base images pinned by digest                                                                      |
| The published image is swapped                    | Keyless Cosign signature and provenance; deployment is by digest                                  |
| A container escape or privilege escalation        | Distroless image with no shell; non-root; read-only filesystem; all capabilities dropped; `no-new-privileges` |
| The unauthenticated application is reachable      | Binds to loopback; Compose publishes ports on `127.0.0.1` only; nothing is deployed before Phase 3 |
| Operational endpoints leak internals              | Actuator on a separate port, exposing only `health` and `metrics`, with details hidden            |
| Error responses leak internals                    | Stack traces, exception names and messages are never rendered                                    |
| Tests pass on a database that behaves differently | In-memory databases are banned by the build; tests use PostgreSQL 18 in Testcontainers            |

## Phase 1: the ledger

The ledger has no endpoints yet. What it adds is data worth attacking and a database role that an
attacker might come to control.

| Risk                                                 | Control                                                                                     |
| ---------------------------------------------------- | ------------------------------------------------------------------------------------------- |
| A bug posts an entry that does not balance           | The entry type cannot be constructed unbalanced; a deferred trigger checks again at commit   |
| A stolen application credential rewrites history     | The application role has no `UPDATE`, `DELETE` or `TRUNCATE` on entries or postings          |
| The application role changes the schema or a trigger | It owns nothing, cannot create objects, and is neither superuser nor `BYPASSRLS`             |
| The migration credential leaks from the application  | The application never holds it: migrations run as a separate short-lived step                |
| A posting lands in the wrong currency                | Checked in Java; a composite foreign key enforces it in the database                         |
| A wallet is overdrawn                                | Checked under a row lock; a `CHECK` constraint enforces the floor in the database            |
| The same event is posted twice                       | A unique constraint on entry type and reference                                              |
| An amount overflows and wraps                        | Exact arithmetic: overflow raises an error and the transaction rolls back                    |
| A stored balance drifts from its postings            | The invariant checker reports it; the rebuild restores it from postings                      |
| A database password is committed or logged           | Generated on first start into volumes; each container mounts only its own                    |

## Accepted for now

- **The application can overwrite stored balances.** Posting has to update them. They are derived
  from postings, so the invariant checker detects a wrong balance and the rebuild corrects it, but
  nothing runs that check on a schedule until Phase 7 adds alerting.
- **The hash-chained audit trail is not there yet.** Until Phase 3, the database grants are the
  only control against rewriting ledger history.
- **The API has no authentication.** It has no endpoints either, and listens on loopback only. Phase
  3 adds identity before anything is deployed.
- **No second reviewer.** With one maintainer, required checks stand in for a second approval.
