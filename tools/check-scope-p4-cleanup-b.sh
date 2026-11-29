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

# pom.xml is forbidden by default. P7 legitimately moved surefire forkCount into
# a "sandbox" profile (A6); that change is accepted only with an explicit opt-in
# plus a structural check that forkCount exists exactly once and lives inside
# <profiles>, so dependency/version edits still fail.
forbidden=(
    src/main
    db
    docs/10-spec.md
    docs/20-eval-cases.md
    docs/00-intent.md
    docs/uml
)
if [ "${SCOPE_ALLOW_POM_PROFILE:-0}" != "1" ]; then
    forbidden+=(pom.xml)
fi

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

if [ "${SCOPE_ALLOW_POM_PROFILE:-0}" = "1" ]; then
    if ! pom=$(git show HEAD:pom.xml 2>/dev/null); then
        echo "FAIL: cannot read HEAD:pom.xml"
        exit 2
    fi
    n=$(printf '%s\n' "$pom" | grep -c '<forkCount>' || true)
    fc_line=$(printf '%s\n' "$pom" | grep -n '<forkCount>' | head -1 | cut -d: -f1)
    p_open=$(printf '%s\n' "$pom" | grep -n '<profiles>' | head -1 | cut -d: -f1)
    p_close=$(printf '%s\n' "$pom" | grep -n '</profiles>' | head -1 | cut -d: -f1)
    if [ "$n" -ne 1 ] || [ -z "$fc_line" ] || [ -z "$p_open" ] || [ -z "$p_close" ] \
        || [ "$fc_line" -lt "$p_open" ] || [ "$fc_line" -gt "$p_close" ]; then
        report "pom.xml forkCount must be exactly once inside <profiles>" \
            "count=$n forkCount_line=$fc_line profiles=$p_open..$p_close"
    fi
    if ! pom_sem=$(python -c '
import re, sys

def sem(text):
    text = re.sub(r"<!--.*?-->", "", text, flags=re.S)
    drop = {
        "<forkCount>0</forkCount>", "<profiles>", "</profiles>",
        "<profile>", "</profile>", "<id>sandbox</id>",
        "<properties>", "</properties>",
    }
    return "\n".join(line.strip() for line in text.splitlines()
                     if line.strip() and line.strip() not in drop)

base = sem(sys.stdin.read())
head = sem(open("pom.xml", encoding="utf-8").read())
print("identical" if base == head else "different")
' <<< "$(git show "${BASE}:pom.xml" 2>/dev/null)"); then
        echo "FAIL: pom.xml semantic comparison failed"
        exit 2
    fi
    if [ "$pom_sem" != "identical" ]; then
        report "pom.xml changed beyond relocating forkCount into <profiles>"
    fi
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
