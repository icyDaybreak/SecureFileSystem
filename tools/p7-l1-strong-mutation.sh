#!/usr/bin/env bash
# P7 L1 strong red-mutation harness (closes P7 audit finding #10).
#
# The reviewed red-mutation only proved that the *arrange* login turns red:
# both failures stopped at AcceptanceTestSupport.login:119 with 500, because the
# throwing AuditWriter stub also broke LOGIN_SUCCESS on the AuditService path.
#
# This harness mutates the product fail-open boundary instead: the
# `catch (RuntimeException)` in AuditService.write rethrows only for LOGOUT and
# PASSWORD_CHANGE. Login still succeeds (fail-open), so the two assertions must
# now fail at the *target* lines (logout 3xx -> 500, password change 204 -> 500).
#
# It backs up AuditService.java, runs only the L1 test class, checks the failure
# location, and restores the file; a non-empty `git diff` aborts.
set -euo pipefail
cd "$(dirname "$0")/.."

FILE=src/main/java/com/sfs/service/AuditService.java
BAK="target/p7-l1-strong-mutation.bak"
LOG=target/p7-l1-strong-mutation.log
mkdir -p target
cp "$FILE" "$BAK"
restore() {
    cp "$BAK" "$FILE"
    if [ -n "$(git diff -- "$FILE")" ]; then
        echo "MUTATION: FAIL (source not restored)" >&2
        exit 3
    fi
}
trap restore EXIT

set +e
source target/test-env.sh
powershell -NoProfile -Command "& '.\tools\mvn.cmd' -q -Dtest=AuditFailOpenLogoutPasswordTest test" >"$LOG" 2>&1
rc=$?
set -e
echo "CONTROL: mvn exit=$rc (expected 0)"
if [ "$rc" -ne 0 ]; then
    echo "MUTATION: FAIL (control run is not green)" >&2
    exit 2
fi

python - "$FILE" <<'PY'
import pathlib
import sys

path = pathlib.Path(sys.argv[1])
text = path.read_text(encoding="utf-8")
anchor = '''            log.warn("audit write failed action={} result={} class={}",
                    action, result, failure.getClass().getSimpleName());'''
if anchor not in text:
    raise SystemExit("FAIL: fail-open catch block not found")
mutant = anchor + '''
            if (AuditActions.LOGOUT.equals(action) || AuditActions.PASSWORD_CHANGE.equals(action)) {
                throw failure; // MUTANT: no fail-open for LOGOUT/PASSWORD_CHANGE
            }'''
path.write_text(text.replace(anchor, mutant, 1), encoding="utf-8")
print("MUTANT: applied")
PY

set +e
source target/test-env.sh
powershell -NoProfile -Command "& '.\tools\mvn.cmd' -q -Dtest=AuditFailOpenLogoutPasswordTest test" >"$LOG" 2>&1
rc=$?
set -e
echo "MUTANT: mvn exit=$rc (expected non-zero)"

python - <<'PY'
import glob
import sys
import xml.etree.ElementTree as ET

reports = glob.glob("target/surefire-reports/TEST-*AuditFailOpenLogoutPasswordTest.xml")
if not reports:
    print("MUTATION: FAIL (no surefire report)")
    sys.exit(1)
root = ET.parse(reports[0]).getroot()
failures = root.findall(".//failure") + root.findall(".//error")
print(f"MUTANT: failures={len(failures)}")
bad = []
messages = []
for failure in failures:
    message = (failure.get("message") or "") + (failure.text or "")
    messages.append(message)
    print("----")
    print("\n".join(line for line in message.splitlines()[:6]))
    if "AcceptanceTestSupport.login" in message:
        bad.append("arrange login failed (weak proof again)")
if len(failures) != 2:
    bad.append(f"expected 2 target failures, got {len(failures)}")
if not any("expected:<204>" in message for message in messages):
    bad.append("password-change failure is not the 204 assertion")
if not any("expected:<3" in message or "audit store unavailable" in message
           for message in messages):
    bad.append("logout failure does not surface the audit outage")
if bad:
    print("MUTATION: FAIL")
    for item in bad:
        print("  " + item)
    sys.exit(1)
print("MUTATION: PASS (target assertions red without arrange breakage)")
PY
