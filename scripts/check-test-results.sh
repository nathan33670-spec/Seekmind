#!/usr/bin/env bash
# Fails unless the JUnit reports of an instrumented run show tests that all passed (ticket M10-04).
# The Android Gradle plugin can end a run whose instrumentation crashed before any test with success:
# its report then holds a single `testRunFailed` failure, which this check turns into a failed job.
#   scripts/check-test-results.sh <directory of TEST-*.xml reports>
set -euo pipefail

dir="${1:?usage: check-test-results.sh <directory of TEST-*.xml reports>}"
[ -d "$dir" ] || { echo "check-test-results: $dir is missing" >&2; exit 2; }

python3 -I - "$dir" <<'PY'
import pathlib, sys, xml.etree.ElementTree as ET

root = pathlib.Path(sys.argv[1])
reports = sorted(root.rglob("TEST-*.xml"))
if not reports:
    sys.exit(f"check-test-results: no TEST-*.xml report under {root}")
passed, problems = 0, []
for report in reports:
    for case in ET.parse(report).getroot().iter("testcase"):
        name = f"{case.get('classname')}#{case.get('name')}"
        failure = case.find("failure")
        if failure is None:
            failure = case.find("error")
        if failure is not None:
            message = (failure.get("message") or failure.text or "").strip().splitlines()
            problems.append(f"{name}: {message[0] if message else 'failed'}")
        elif case.find("skipped") is None:
            passed += 1
if problems:
    print(f"check-test-results: {len(problems)} failed test(s) in {root}:", file=sys.stderr)
    for problem in problems[:20]:
        print(f"  {problem}", file=sys.stderr)
    sys.exit(1)
if passed == 0:
    sys.exit(f"check-test-results: no test passed in {root}")
print(f"check-test-results: OK ({passed} passed, {len(reports)} report(s)).")
PY
