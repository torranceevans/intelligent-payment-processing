# 003 · Deterministic synthetic risk

R1 engineering decision. The defaults in application.properties are reproducible demonstration fixtures. They carry no real fraud calibration or stand-in authority. Product review is required for any actual policy use.

Resolve merchant category from the local merchant table. Check inactive account, disabled instrument and insufficient funds first, in that order. Eligibility failures produce a decline and no risk findings. For eligible purchases evaluate all rows below in order. Any hit declines. The first hit supplies the primary reason. Store the ordered list and an effective policy identifier on the decision. The ID encodes algorithm revision, maximum cents, blocked category, window seconds, approval limit and decline limit. Replays read the immutable result.

| Reason | Default trigger | Example control |
|---|---|---|
| AMOUNT_LIMIT | More than 75000 cents | 75000 allowed |
| CATEGORY_BLOCKED | GAMING, via shop_arcade | BOOKS via shop_books |
| VELOCITY_LIMIT | At least 3 prior approvals in 60 seconds | First 3 approvals may pass |
| REPEATED_DECLINES | At least 2 prior declines in 60 seconds excluding this primary reason | Lockout alone cannot extend itself |

The last rule simulates throttling repeated failed attempts. It can block legitimate retries with fresh keys, including after insufficient funds. Thresholds are startup configuration under ippre.risk. Keep one configuration across any instances. Every change to algorithm semantics needs a version change. The merchant fixture is static for this release.

Authorization captures server UTC time after the account lock, truncated to PostgreSQL microseconds. History includes previous committed decisions in (now − window, now], including simultaneous timestamps, on all instruments of that account. An approved decision counts even if reversed. Replays do not count twice. A future timestamp during risk lookup fails processing and rolls back. No distributed clock service is provided. Keep the host clock synchronized. Separate instances with significant skew are outside this local demonstration. No probabilistic scoring, secondary cache or network dependency is needed.
