#!/usr/bin/env bash
# P4-cleanup-B scope guard (test-only card).
# Fails when src/main, db, pom.xml, the frozen spec/eval/intent/uml inputs,
# or any *existing* test file changed. New files under src/test are allowed.
set -euo pipefail
cd "$(dirname "$0")/.."

fail=0

report() {
    echo "FAIL: $1"
    shift
    printf '  %s\n' "$@"
    fail=1
}

forbidden=(
    src/main
    db
    pom.xml
    docs/10-spec.md
    docs/20-eval-cases.md
    docs/00-intent.md
    docs/uml
)

if ! tracked=$(git status --porcelain -- "${forbidden[@]}"); then
    echo "FAIL: git status failed"
    exit 2
fi
if [ -n "$tracked" ]; then
    report "product/spec/uml paths changed (must be 0):" "$tracked"
fi

if ! existing_tests=$(git diff --name-status HEAD --diff-filter=MDRT -- src/test); then
    echo "FAIL: git diff failed"
    exit 2
fi
if [ -n "$existing_tests" ]; then
    report "existing test files modified/deleted/renamed (must be 0):" "$existing_tests"
fi

if ! whitespace=$(git diff --check); then
    report "git diff --check reported whitespace errors:" "$whitespace"
fi

if [ "$fail" -ne 0 ]; then
    echo "SCOPE-GUARD: FAIL"
    exit 1
fi

echo "SCOPE-GUARD: PASS"
echo "src/main=0 db=0 pom.xml=0 spec/eval/intent/uml=0 existing-tests=0"
