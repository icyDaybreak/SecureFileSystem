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
    if [ "${REWORK_ALLOW_TESTS:-0}" = "1" ]; then
        unexpected=""
        while IFS=$'\t' read -r status path; do
            [ -z "${path:-}" ] && continue
            case "$path" in
                src/test/java/com/sfs/acceptance/CleanupBNegotiationAcceptanceTest.java|\
                src/test/java/com/sfs/acceptance/CleanupCCryptoAcceptanceTest.java|\
                src/test/java/com/sfs/acceptance/CleanupCRealHttpAcceptanceTest.java)
                    ;;
                *) unexpected+="$status"$'\t'"$path"$'\n' ;;
            esac
        done <<< "$existing_tests"
        if [ -n "$unexpected" ]; then
            report "rework edited tests outside the three allowlisted acceptance files:" "$unexpected"
        fi
    else
        report "existing test files modified/deleted/renamed (must be 0):" "$existing_tests"
    fi
fi

if ! whitespace=$(git diff --check); then
    report "git diff --check reported whitespace errors:" "$whitespace"
fi

# Commit-level check. The working-tree checks above cannot prove that the
# reviewed commit itself left product code untouched, so compare it with an
# explicit base (default: the commit's parent).
BASE="${BASE:-${1:-HEAD^}}"
if ! git rev-parse --verify "${BASE}^{commit}" >/dev/null 2>&1; then
    echo "FAIL: base revision not found: $BASE"
    exit 2
fi
if ! commit_changes=$(git diff --name-status "$BASE" HEAD -- "${forbidden[@]}"); then
    echo "FAIL: git diff $BASE HEAD failed"
    exit 2
fi
if [ -n "$commit_changes" ]; then
    report "commit $BASE..HEAD changed product/spec/uml paths (must be 0):" "$commit_changes"
fi

if [ "$fail" -ne 0 ]; then
    echo "SCOPE-GUARD: FAIL"
    exit 1
fi

echo "SCOPE-GUARD: PASS"
if [ "${REWORK_ALLOW_TESTS:-0}" = "1" ]; then
    echo "src/main=0 db=0 pom.xml=0 spec/eval/intent/uml=0 existing-tests=allowlisted-rework"
else
    echo "src/main=0 db=0 pom.xml=0 spec/eval/intent/uml=0 existing-tests=0"
fi
echo "commit=$BASE..HEAD forbidden=0"
