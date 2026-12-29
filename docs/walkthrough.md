# Reverse engineering the payment path

Use the [service source](../src/main/java/dev/ippre), [migration directory](../src/main/resources/db/migration) and [tests](../src/test/java/dev/ippre) together. Each step below names the file relative to one of those directories.

```mermaid
sequenceDiagram
    participant C as Synthetic client
    participant A as PaymentApi
    participant P as Payments
    participant D as PostgreSQL
    C->>A: POST purchase and request key
    A->>P: Validated Purchase, key, correlation
    P->>D: Lock key and inspect receipt
    alt Recorded input
        D-->>P: Original result or conflict
    else New command
        P->>D: Lock account and read eligibility inputs
        P->>D: Write decision and reserve if approved
        P->>D: Append receipt and commit
    end
    P-->>C: Decision or safe error
    C->>A: Settle held decision
    A->>P: New command
    P->>D: Lock key then account and verify state
    P->>D: Close hold, adjust projections, append posting and receipt
    D-->>P: Commit
    P-->>C: Settled
```

1. Start at `Application.java`. Spring constructs the controller, transactional service and JDBC adapters. The application clock uses UTC. Compare `PaymentsIT.Time` to see why time boundaries need no sleeps.
2. Follow `api/Correlation.java` and `api/PaymentApi.java`. Each attempt gets an independent trace UUID. Only the client key identifies a retry. An invalid request stops before lookup. Compare the body tests in `HealthIT.strictContract`.
3. Read `authorization/Payments.authorize` with `audit/Receipts.once`. The supplied function runs only for a new request. The service proxy commits after the receipt write. Inspect `PaymentsIT.lateFaultRollsBackEveryWriteAndRetryWorks` to see why a separate audit transaction could be dangerous.
4. Compare `authorization/Reason.java` to `account/Account.available`. A 30000-cent hold reduces availability from 100000 to 70000. A second 70001-cent attempt declines. Decisions are durable even when declined.
5. Read `hold/State.java`, `hold/Holds.java` and `Payments.transition`. For settlement, held drops by 30000 and posted drops by 30000. For reversal only held drops. Follow `PaymentsIT.settleVersusReverse` to see how a second transaction observes the terminal state.
6. Inspect `ledger/Ledger.java` with V1 and V3. Settlement debits customer liability and credits clearing. Review `PaymentsIT.constraintsAndDiscrepancy` for the difference between preventing an impossible negative reservation and detecting a plausible but incorrect total.

## First independent exercise

In a disposable branch, add a test proving a declined authorization still replays its original reason after another hold is released. Explain why the same payload with a new key can behave differently. Identify the database statement that would expose an incorrect second decision.

## Interview prompts

Explain why an account lock alone does not identify duplicates, why a key alone does not prevent competing purchases, and which parts of the decision must survive a restart. Discuss hot-account contention and how to measure it before redesign. For a consulting interview, identify the client's retry boundary and the evidence you would need before recommending any change to settlement behavior.

## Risk extension

Between eligibility and the decision insert, follow `risk/Risk.assess` and `risk/Policy.evaluate`. The first queries committed account history while the lock is held. The second orders all matching rules deterministically. Compare `PolicyTest.boundariesAndCombinedOrder` with `PaymentsIT.concurrentVelocityAcrossTokensAndWindowBoundary` to distinguish a rule error from a stale database read.
