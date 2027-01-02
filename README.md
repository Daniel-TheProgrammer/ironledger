# Ironledger

[![ci](https://github.com/Daniel-TheProgrammer/ironledger/actions/workflows/ci.yml/badge.svg)](https://github.com/Daniel-TheProgrammer/ironledger/actions/workflows/ci.yml)
[![codeql](https://github.com/Daniel-TheProgrammer/ironledger/actions/workflows/codeql.yml/badge.svg)](https://github.com/Daniel-TheProgrammer/ironledger/actions/workflows/codeql.yml)

A security-first digital wallet and payments platform in Java and Spring Boot.

Customers hold wallets and send money. Merchants accept payments, issue refunds and receive signed
webhooks. Operators investigate fraud and reconcile the books.

> **The promise.** Money is never lost, duplicated or created, even when requests race, clients
> retry, the bank times out or the process is killed halfway.

Ironledger moves no real money and accepts no real card data. It is engineered as if it did.

## Status

**Phase 1, Ledger core.** A double-entry ledger that PostgreSQL guards independently of the Java
code: unbalanced entries are rejected at commit, and the application's database role cannot change
history. There are no business endpoints yet; those start with transfers in Phase 2. The
[delivery phases](docs/architecture.md#delivery-phases) list what comes next.

## Run it

The only requirement is Docker.

```sh
docker compose -f deploy/compose.yaml up --build
```

That builds the image, generates the database passwords, starts PostgreSQL 18, applies the schema
migrations and then starts the application.
Then:

```sh
curl http://localhost:9090/actuator/health
# {"status":"UP"}
```

| Port | Purpose            |
| ---- | ------------------ |
| 8080 | API                |
| 9090 | Health and metrics |
| 5432 | PostgreSQL         |

All three are published on `127.0.0.1` only. If one is taken, pick another:

```sh
IRONLEDGER_API_PORT=18080 IRONLEDGER_DB_PORT=15432 docker compose -f deploy/compose.yaml up --build
```

Stop it with `docker compose -f deploy/compose.yaml down`. Add `--volumes` to also delete the
database and its generated passwords.

Upgrading from v0.1: the database roles changed, so run `down --volumes` once before starting.

## Build and test

Requires JDK 25 or newer, and Docker for the integration tests. Maven comes with the wrapper.

```sh
./mvnw verify            # unit, architecture and integration tests, then the coverage gate
./mvnw test              # unit and architecture tests only, no containers
./mvnw spotless:apply    # format the code
./mvnw spotless:check    # fail on unformatted code, as CI does
```

Integration tests start PostgreSQL 18 in Testcontainers. In-memory databases are banned by the
build, because they do not reproduce PostgreSQL's locking, deferred triggers or row-level security.

To run the application from an IDE against the Compose database:

```sh
docker compose -f deploy/compose.yaml up --build --detach migrate
export IRONLEDGER_DB_USERNAME=ironledger_app
export IRONLEDGER_DB_PASSWORD="$(docker compose -f deploy/compose.yaml exec postgres cat /run/secrets/postgres/app.password)"
./mvnw -pl app spring-boot:run
```

## Layout

```
.github/            workflows (ci, codeql, release, nightly), Dependabot, code owners
app/                the Spring Boot application, one package per module
deploy/             Compose file and database role setup; Helm chart and policies from Phase 7
docs/               architecture, threat model, decision records
```

## Documentation

- [Architecture](docs/architecture.md): modules, the rules the build enforces, delivery phases
- [Threat model](docs/threat-model.md): what can go wrong and what stands in the way
- [Decision records](docs/adr/README.md): why things are the way they are
- [Security policy](SECURITY.md): reporting a vulnerability, verifying a release

## Technology

Java 25, Spring Boot 4.2, Spring Modulith 2.2, PostgreSQL 18, Testcontainers 2, ArchUnit, Maven.
Kafka, Redis, Keycloak and Vault join in later phases.

## Contributing

- Short-lived branches, one topic per pull request, squash merge.
- [Conventional commit](https://www.conventionalcommits.org/) messages.
- A bug fix begins with a failing test.
- Every gate in CI must pass. `main` accepts nothing else.
