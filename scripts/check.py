"""Repository hygiene and exact Maven coordinate advisory check."""
import json
from pathlib import Path
import re
import subprocess
import sys

secret = re.compile(r"-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY|AKIA[A-Z0-9]{16}|"
                    r"gh[pousr]_[A-Za-z0-9]{30,}|(?i:password|api_key)\s*[:=]\s*['\"][^$'\"]{8,}['\"]")
for root in ["src", "scripts", ".github", "docs", "pom.xml", "README.md"]:
    for path in ([Path(root)] if Path(root).is_file() else Path(root).rglob("*")):
        if not path.is_file() or "__pycache__" in path.parts:
            continue
        source = path.read_text()
        if secret.search(source) or re.search(r"\b\d{13,19}\b", source):
            sys.exit(f"Potential sensitive content in {path}")
        if re.search(r"[ \t]+$|\t", source, re.M) or not source.endswith("\n"):
            sys.exit(f"Whitespace violation in {path}")
        if path.suffix == ".java" and re.search(r"\b(float|double)\b|System\.out|printStackTrace", source):
            sys.exit(f"Unsafe money type or logging in {path}")
print("Whitespace, source safety and secret patterns passed")

if "--advisories" in sys.argv:
    queries = []
    for line in Path("target/dependencies.txt").read_text().splitlines():
        fields = line.strip().split(" ")[0].split(":")
        if len(fields) >= 5 and fields[2] == "jar":
            queries.append({"package": {"name": ":".join(fields[:2]), "ecosystem": "Maven"},
                            "version": fields[-2]})
    if not queries:
        sys.exit("No Maven dependencies found")
    result = subprocess.check_output(["curl", "-fsS", "--retry", "2", "--max-time", "45",
                                      "-H", "Content-Type: application/json", "-d", "@-",
                                      "https://api.osv.dev/v1/querybatch"],
                                     input=json.dumps({"queries": queries}).encode())
    Path("target/osv.json").write_bytes(result)
    hits = [(q, r) for q, r in zip(queries, json.loads(result)["results"], strict=True) if r]
    print(f"OSV checked {len(queries)} dependencies, {len(hits)} findings")
    if hits:
        sys.exit(str(hits))
