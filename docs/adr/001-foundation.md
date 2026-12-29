# 001 · Local application boundaries

Accepted for R1 on 2026-12-29. Revisit these boundaries when adding observability.

One Java 21 application exposes loopback HTTP. Spring MVC handles transport, application services own transactions and feature packages own SQL. Keep value types and decisions independent of transport and framework. JDBC makes locking order and aggregate queries explicit without ORM flush timing. Flyway owns schema changes. A local PostgreSQL cluster per run exercises real isolation and constraints without a container daemon. Costs include handwritten SQL and a native binary prerequisite. Keep the existing Maven 3.9.9 toolchain pinned by the verifier. No external services or async financial writes.
