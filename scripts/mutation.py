"""Prove the exact-funds boundary test detects a real source mutation in isolation."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import xml.etree.ElementTree as xml

with tempfile.TemporaryDirectory(prefix="ippre-mutation-") as directory:
    root = Path(directory)
    shutil.copy("pom.xml", root)
    shutil.copytree("src", root / "src")
    reason = root / "src/main/java/dev/ippre/authorization/Reason.java"
    original = reason.read_text()
    boundary = "purchase.cents() > account.available()"
    if original.count(boundary) != 1:
        raise RuntimeError("Unexpected eligibility implementation")
    reason.write_text(original.replace(boundary, boundary.replace(">", ">=")))
    test = "eligibilityPrecedenceAndExactFunds"
    command = ["mvn", "-B", "-ntp", "clean", "test", "-Dtest=DomainTest#" + test]
    report = root / "target/surefire-reports/TEST-dev.ippre.DomainTest.xml"
    log = Path("target/mutation.log")
    with log.open("w") as output:
        def execute():
            return subprocess.call(command, cwd=root, stdout=output, stderr=subprocess.STDOUT, timeout=240)

        failed = execute()
        failure = xml.parse(report).find(f"testcase[@name='{test}']/failure")
        if failed != 1 or failure is None or "expected: <APPROVED> but was: <INSUFFICIENT_FUNDS>" not in failure.text:
            raise RuntimeError("Mutation did not trigger the expected assertion")
        print("Mutation detected by DomainTest, Maven exit 1 as expected")
        reason.write_text(original)
        if execute() != 0 or xml.parse(report).getroot().get("tests") != "1":
            raise RuntimeError("Restored source failed")
        print("Restored exact-funds test passed, Maven exit 0")
