# Local operations and security boundary

Run only on a trusted single-user machine. No authentication, tenant separation or public access. All accounts, tokens, balances and merchant categories are fictitious. Do not use customer identifiers, card details, secrets or actual transfers. Do not forward ports. There is no cloud, payment network or broker dependency.

## Start and stop

Use the release verifier for the scripted run. For interactive requests after a successful build, run the following from the project root.

```bash
python3 scripts/cluster.py java -jar target/ippre-1.0.0-SNAPSHOT.jar
```

The helper requires a non-root account with PostgreSQL server tools. It creates a private temporary data directory, local random port and fresh password, starts PostgreSQL and supplies the process environment. Flyway creates the schema and examples. Use the [HTTP contract](openapi.yaml) with the default loopback port 8080. Ctrl-C ends the interactive process. Normal exit stops the cluster and disposes only its temporary directory. Each invocation starts fresh. Never point these tests at a shared database. An interrupted run can leave a process. Inspect its command and directory first, then use pg_ctl for that exact disposable data directory only. Never use a machine-wide database reset.

## Triage

- For invalid input inspect the contract. IDs and tokens are case sensitive. Never add request bodies to logs.
- For 409 compare the operation and original input with the key. A state conflict may mean another terminal action won. A due reservation needs explicit expiry.
- For timeout or 503 retain the key and payload. Check /health, server logs by correlation UUID and database availability. Retry unchanged after recovery. A fresh key may duplicate a successful but unacknowledged purchase.
- For reconciliation findings pause new operations. Compare affected account, decision, reservation, receipt and journal IDs using read-only SQL. The view and definitions are in [V3](../src/main/resources/db/migration/V3__reconciliation.sql). Preserve evidence before disposing the sandbox. Never edit a posting to balance a projection.
- For a dependency finding inspect target/osv.json with target/dependencies.txt, update compatible pins, rebuild and rerun. A failed lookup blocks release. Build and test artifacts in target are replaced by the next clean run.

## Control limits

Loopback, generated correlation, restricted input vocabulary, 1 KiB authorization body cap, prepared parameters, transaction deadlines, database constraints and logging only correlation IDs and response statuses for requests reduce risk. The local role owns its isolated schema and cluster. History triggers cannot protect against an administrator. The secret check is pattern-based and OSV checks resolved Maven jars including test dependencies. Neither covers every secret, plugin, system package or vulnerability. The verifier sends public Maven coordinates to OSV, never business requests. Authentication, abuse protection, load benchmarking and deployment verification remain future work.
