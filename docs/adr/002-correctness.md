# 002 · Payment and accounting invariants

Accepted for the single-client USD simulation. Engineering owns review before any multi-client or asynchronous expansion.

## Transaction protocol

Each service mutation uses one Spring transaction on PostgreSQL READ COMMITTED. Acquire a transaction advisory lock over operation and client key. The primary key on the immutable receipt remains authoritative. The query after the lock observes the previous commit. Hash collisions serialize unrelated calls without changing identity. Compare the full canonical tuple directly, using separators excluded by the grammar, or the normalized target UUID. On a match return the recorded outcome without re-evaluation. On mismatch return 409. Only committed decisions and effects consume keys, including declines. Different verbs have separate scopes. Keep receipts for the life of this sandbox.

Acquire the account row before reading availability or time. The instrument row is locked too during authorization. Lifecycle commands resolve the immutable owner and lock the same account before fetching hold state in a new statement. No operation spans two accounts. Account serialization costs throughput for hot keys but avoids cross-instance overspend and velocity races. Timeouts roll back. A caller with an uncertain commit retries the same key and payload. No external calls occur inside this boundary.

## Domain and lifecycle

An instrument is a synthetic account lookup token. A merchant maps to a server-owned category. Purchase holds positive signed 64-bit integer cents in USD. No rounding, conversions, partial captures, refunds or transfers. An authorization is an immutable decision. The reservation shares its ID. Approval creates one reservation, a decline none. Posted is the projection of customer ledger credits less debits. Held is the projection of open reservations. Available equals posted minus held.

```mermaid
stateDiagram-v2
    [*] --> DECLINED
    [*] --> HELD
    HELD --> REVERSED: before deadline
    HELD --> SETTLED: before deadline
    HELD --> EXPIRED: at or after deadline
```

An explicit expire command releases a due reservation. There is no background sweeper in R1. Funds remain reserved until release. A reversal releases held cents. Settlement reduces both held and posted, so availability stays constant.

## Ledger

One immutable journal row carries a positive amount and currency shared by two generated legs. Opening debits FUNDING and credits CUSTOMER. Settlement debits CUSTOMER and credits CLEARING. One internal full correction can debit CLEARING and credit CUSTOMER against a prior settlement. It leaves the settled hold and original posting intact. The decision, owner and amount form a composite foreign key. A partial unique index limits openings, and decision plus kind limits subsequent postings. Update, delete and truncate triggers guard history against routine mistakes. The database owner can change schema, so this does not provide tamper resistance.

V3 evaluates journal totals, reservation sums and decision-to-effect relationships in one snapshot. It reports mismatches without applying repairs. The window index supports a bounded history query. The full reconciliation scan intentionally favors audit clarity over incremental speed. A mismatch warrants stopping mutations and examining the decision, receipt and journal before any separately reviewed correction.
