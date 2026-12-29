"""Exercise the packaged application inside cluster.py using only local synthetic data."""
import contextlib
import http.client
import json
from pathlib import Path
import subprocess
import time
import uuid
from cluster import free_port


def expect(actual, expected):
    if actual != expected:
        raise RuntimeError(f"Expected {expected!r}, received {actual!r}")


@contextlib.contextmanager
def server(log, abrupt=False):
    port = int(free_port())
    proc = subprocess.Popen(["java", "-XX:TieredStopAtLevel=1", "-jar",
                             "target/ippre-1.0.0-SNAPSHOT.jar", f"--server.port={port}"],
                            stdout=log, stderr=subprocess.STDOUT)

    def call(path, key=None, data=None, status=200):
        conn = http.client.HTTPConnection("127.0.0.1", port, timeout=15)
        try:
            headers = {"Idempotency-Key": "req_" + key} if key else {}
            if data:
                headers["Content-Type"] = "application/json"
            conn.request("POST" if key else "GET", path, json.dumps(data) if data else None, headers)
            response = conn.getresponse()
            expect(response.status, status)
            uuid.UUID(response.getheader("X-Correlation-ID"))
            return json.loads(response.read())
        finally:
            conn.close()

    try:
        deadline = time.monotonic() + 90
        while True:
            if proc.poll() is not None or time.monotonic() > deadline:
                raise RuntimeError("Startup failed, inspect target/demo.log")
            try:
                expect(call("/health"), {"status": "UP"})
                break
            except ConnectionRefusedError:
                time.sleep(0.3)
        yield call
    finally:
        if abrupt:
            proc.kill()
        else:
            proc.terminate()
        try:
            proc.wait(timeout=20)
        except subprocess.TimeoutExpired:
            proc.kill()
            proc.wait(timeout=5)


auth = "/v1/authorizations"
balance = "/v1/accounts/"
purchase = dict(token="fake_alpha", merchant="shop_books", cents=30000, currency="USD")
opening = dict(posted=100000, held=0, available=100000)
logfile = Path("target/demo.log")
with logfile.open("w") as log:
    with server(log, abrupt=True) as api:
        expect(api(balance + "fake_alpha"), opening)
        first = api(auth, "one", purchase)
        expect(first["reason"], "APPROVED")
        expect(api(balance + "fake_alpha"), dict(posted=100000, held=30000, available=70000))
        print("Approval reserved 30000, posted 100000, available 70000")
        expect(api(auth, "one", purchase), first)
        expect(api(auth, "one", dict(purchase, cents=1), 409)["reason"], "KEY_CONFLICT")
        expect(api(auth, "two", dict(purchase, cents=70001))["reason"], "INSUFFICIENT_FUNDS")
        reverse = f"{auth}/{first['id']}/reverse"
        expect(api(reverse, "undo"), api(reverse, "undo"))
        expect(api(balance + "fake_alpha"), opening)
        print("Replay, conflict, insufficient funds and single release passed")
        second = api(auth, "three", dict(purchase, token="fake_beta"))
        settle = f"{auth}/{second['id']}/settle"
        receipt = api(settle, "post")
        expect(receipt["state"], "SETTLED")
    with server(log) as api:
        expect(api(settle, "post"), receipt)
        expect(api(balance + "fake_beta"), dict(posted=70000, held=0, available=70000))
        print("Restart and settlement replay passed, posted and available 70000")
        fraud = dict(purchase, token="fake_gamma", merchant="shop_arcade", cents=75001)
        blocked = api(auth, "fraud", fraud)
        expect(blocked["state"], "DECLINED")
        expect(blocked["findings"], ["AMOUNT_LIMIT", "CATEGORY_BLOCKED"])
        expect(api(auth, "fraud", fraud), blocked)
        expect(api(balance + "fake_gamma"), opening)
        print("Risk decline", blocked["policy"], blocked["findings"])
        expect(api("/v1/reconciliation"), [])
        print("Reconciliation returned zero discrepancies")

for marker in ("fake_alpha", "shop_books", "req_one", "fake_beta"):
    if marker in logfile.read_text():
        raise RuntimeError("Request data found in server log")
