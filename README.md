# Intelligent Payment Processing & Risk Engineering

A local synthetic payments lab built with Java 21, Spring Boot 4.2.1, JDBC, Flyway and PostgreSQL. Follow a $300 authorization from a $1,000 opening balance through reversal or simulated settlement. Retry across an application restart and inspect what prevents a second posting.

**Use fake fixtures only.** This unauthenticated API is for a trusted loopback environment. It has no connection to real money, customers, processors or networks. Development is AI-assisted.

## Reproduce the demo

The Git release tag is `v1.0.0`. The verified local demo retains the Maven artifact name `ippre-1.0.0-SNAPSHOT.jar`.

Use a non-root Linux account with JDK 21, Maven 3.9.9, PostgreSQL 17 server binaries accessible via pg_config, Bash, GNU timeout, Python 3.11+ and curl. Allow Maven Central dependency resolution and the OSV batch advisory query. From this checkout run

```bash
./scripts/verify.sh --release R1
```

No existing database or manual credentials required. The script creates disposable loopback clusters and starts its own application processes. It runs the following profiles cumulatively.

| Command | Coverage |
|---|---|
| `./scripts/verify.sh --fast` | Source checks, unit tests and executable jar |
| `./scripts/verify.sh --full` | Also fresh migrations, real HTTP and PostgreSQL tests, rollback, races, reconciliation and OSV |
| `./scripts/verify.sh --release R1` | Also packaged demo, abrupt application restart, replay and an isolated mutation test |

Success exits 0. Unsupported profiles exit 2. Failures and missing verification dependencies return nonzero. There is no load run in R1. Reports are under target. For an interactive session see [operations](docs/operations.md) and [OpenAPI](docs/openapi.yaml).

## What to inspect

| Step | Posted | Held | Available |
|---|---:|---:|---:|
| Open fake_alpha | $1,000 | $0 | $1,000 |
| Authorize and replay $300 | $1,000 | $300 | $700 |
| Reverse once | $1,000 | $0 | $1,000 |
| Settle a separate $300 purchase on fake_beta | $700 | $0 | $700 |

The demo also reuses a key with changed input, attempts to overspend, and submits an above-limit gaming purchase on fake_gamma. The risk response lists both findings. A successful reconciliation returns an empty array.

```mermaid
flowchart LR
    Client[Local synthetic client] --> API[Spring MVC]
    subgraph Java application
        API --> P[Payments]
        P --> K[Receipts]
        P --> A[Accounts]
        P --> R[Risk]
        P --> H[Holds]
        P --> L[Ledger]
    end
    K & A & R & H & L --> DB[(PostgreSQL)]
```

## Repository map

- [Application modules](src/main/java/dev/ippre) and [migrations](src/main/resources/db/migration)
- [Tests](src/test/java/dev/ippre), [risk-based matrix](docs/testing.md), [verification scripts](scripts) and [CI definition](.github/workflows/verify.yml)
- [Foundation decision](docs/adr/001-foundation.md), [money, lifecycle and ledger](docs/adr/002-correctness.md), [synthetic risk policy](docs/adr/003-risk.md)
- [Operating limits](docs/operations.md) and [verification evidence](docs/evidence/r1-tests.txt)
- [Walkthrough and sequence](docs/walkthrough.md)

R1 supports reversal, full settlement and explicit expiry. Partial capture and refunds are outside this release. There is no background expiry job, public deployment, authentication, broker, degraded-mode approval or performance certification.
