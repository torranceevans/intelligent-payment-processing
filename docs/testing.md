# R1 test matrix

Follow [the verification log](evidence/r1-tests.txt) for observed runs and [the verifier](../scripts/verify.sh) for invocation. Each release run makes separate PostgreSQL clusters for tests and for the packaged demo. The fast profile covers Java unit tests, packaging, dependency inventory and source checks only.

| Failure risk | Check | Required evidence |
|---|---|---|
| Rounding or overspending | DomainTest, PaymentsIT.simultaneousOverspend | Positive USD integer cents through Long.MAX_VALUE. Exactly one 60000 approval against 100000 |
| Invalid transport | HealthIT.strictContract, BoundaryTest (mocked request) | Reject malformed and duplicate fields, unknown fields, numeric coercion, nonpositive money, wrong currency, missing key, unknown instrument or merchant |
| Lost decision | HealthIT, PaymentsIT.replayConflictAndRelease | Audit correlation and exactly one durable receipt per committed operation. Decline carries reason and no hold |
| Duplicate effect | PaymentsIT.simultaneousDuplicates, concurrentChangedPayload, demo.py | Same result for identical retry. Conflict for changed payload. One effect after application restart |
| Double release | DomainTest, PaymentsIT.explicitExpiry and settleVersusReverse | One terminal action, zero remaining reservation, no capture at deadline |
| Partial commit | PaymentsIT.lateFaultRollsBackEveryWriteAndRetryWorks | Injected API failure returns a sanitized 503. Receipt insert failure leaves no decision or posting and exact prior balances. Retry succeeds |
| Accounting drift | PaymentsIT.journalAndCompensation, constraintsAndDiscrepancy | Balanced USD legs, immutable posting, rejected duplicate, one offsetting entry. Report both projection faults, no auto-repair |
| Evasion of limits | PolicyTest, PaymentsIT, HealthIT.statusAndRiskDeclines | Ordered findings, effective version, one shared velocity budget, exact time boundaries, no hold for a decline |
| Silent test regressions | reports.py and mutation.py | Require reports with zero skipped cases. Injected boundary defect must fail the named test and pass after restoration |
| Input disclosure | check.py and demo.py | Pattern scan, resolved dependency audit and no selected request markers in packaged application logs |

HealthIT parses the OpenAPI document to check returned POST statuses, required keys and allowed state or error values. It does not run a comprehensive OpenAPI validator.

The two-worker races synchronize at a barrier and use separate Spring transactions against one PostgreSQL instance. They check outcomes, balances and reconciliation after completion. They do not exhaustively schedule all possible interleavings. Domain tests use deterministic values. Integration tests use an injected UTC clock. The demo uses the system clock. Faults are injected only in disposable fixtures. No latency target or throughput claim is inferred from the test times.
