#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
case "$# $*" in
    "1 --fast"|"1 --full"|"2 --release R1") ;;
    *) echo "Usage: $0 --fast | --full | --release R1 (load reserved for S16)" >&2; exit 2 ;;
esac
export JAVA_TOOL_OPTIONS="${JAVA_TOOL_OPTIONS:-} -XX:TieredStopAtLevel=1"
mvn -version | grep 'Apache Maven 3\.9\.9'
java -version 2>&1 | grep 'version "21\.'
python3 scripts/check.py
build=(mvn -B -ntp clean verify dependency:list -DoutputFile=target/dependencies.txt)
if [[ $1 == --fast ]]; then
    echo 'Fast checks omit PostgreSQL, HTTP and online advisory lookup'
    timeout 480 "${build[@]}"
else
    python3 scripts/cluster.py timeout 480 "${build[@]}" '-Dtest=*Test,*IT'
    python3 scripts/check.py --advisories
fi
python3 scripts/reports.py "$1"
if [[ $1 == --release ]]; then
    python3 scripts/cluster.py python3 scripts/demo.py
    python3 scripts/mutation.py
fi
