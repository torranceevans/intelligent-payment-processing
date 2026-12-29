"""Require actual JUnit results for each selected test class."""
from pathlib import Path
import sys
import xml.etree.ElementTree as xml

reports = Path("target/surefire-reports")
files = list(Path("src/test/java").rglob("*Test.java"))
if sys.argv[1] != "--fast":
    files.extend(Path("src/test/java").rglob("*IT.java"))
if not files:
    sys.exit("Missing test suite")
for test in files:
    name = ".".join(test.relative_to("src/test/java").with_suffix("").parts)
    suite = xml.parse(reports / f"TEST-{name}.xml").getroot()
    if not suite.findall("testcase") or any(int(suite.get(k)) for k in ("failures", "errors", "skipped")):
        sys.exit(f"Incomplete test evidence for {test}")
