#!/usr/bin/env bash
# C-05 real startup check: the packaged application must exit 1 and print the
# frozen master-key message exactly once for every invalid key shape.
# This covers the process-level chain that JUnit cannot fork in this sandbox.
set -u

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT/target/review-p4-cleanup-b"
JAR="$ROOT/target/secure-file-system-0.1.0-SNAPSHOT.jar"
MESSAGE="SFS_MASTER_KEY is missing or invalid: expected Base64-encoded 32 bytes"

mkdir -p "$OUT"

if [ "${C05_SKIP_BUILD:-0}" != "1" ]; then
    echo "C05: building the packaged jar"
    "$ROOT/tools/mvn.cmd" -q -Dmaven.test.skip=true package || {
        echo "C05: BUILD FAILED" >&2
        exit 1
    }
fi
[ -f "$JAR" ] || { echo "C05: missing $JAR" >&2; exit 1; }

if [ -f "$ROOT/target/test-env.sh" ]; then
    set -a
    # shellcheck disable=SC1091
    . "$ROOT/target/test-env.sh"
    set +a
fi

JAVA_BIN="java"
if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/java" ]; then
    JAVA_BIN="$JAVA_HOME/bin/java"
fi

pass=0
fail=0

run_case() {
    name="$1"
    key="$2"
    log="$OUT/c05-$name.log"

    if [ "$key" = "__UNSET__" ]; then
        ( unset SFS_MASTER_KEY; timeout 60 "$JAVA_BIN" -jar "$JAR" ) >"$log" 2>&1
    else
        ( export SFS_MASTER_KEY="$key"; timeout 60 "$JAVA_BIN" -jar "$JAR" ) >"$log" 2>&1
    fi
    rc=$?

    if [ "$rc" -ne 1 ]; then
        echo "C05: $name expected exit 1, got $rc (log $log)" >&2
        fail=$((fail + 1))
        return
    fi

    count=$(grep -cF "$MESSAGE" "$log" || true)
    if [ "$count" -ne 1 ]; then
        echo "C05: $name expected frozen message once, got $count (log $log)" >&2
        fail=$((fail + 1))
        return
    fi

    if [ "$name" != "blank" ] && [ "$key" != "__UNSET__" ] && [ -n "$key" ] \
            && grep -qF -- "$key" "$log"; then
        echo "C05: $name leaked the supplied key value (log $log)" >&2
        fail=$((fail + 1))
        return
    fi

    echo "C05: $name PASS (exit 1, frozen message once)"
    pass=$((pass + 1))
}

K31=$(printf 'A%.0s' {1..31} | base64 | tr -d '\n')
K33=$(printf 'A%.0s' {1..33} | base64 | tr -d '\n')

run_case missing __UNSET__
run_case blank "   "
run_case malformed "@@@not-base64@@@"
run_case length31 "$K31"
run_case length33 "$K33"

if [ "$fail" -ne 0 ]; then
    echo "C05: FAIL ($pass passed, $fail failed)" >&2
    exit 1
fi

echo "C05: PASS ($pass cases; exit 1 + frozen message once each)"
