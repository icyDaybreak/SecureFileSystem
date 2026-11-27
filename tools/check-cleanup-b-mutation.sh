#!/usr/bin/env bash
# P4-cleanup-B mutation check (test-only tool).
#
# Temporarily raises UploadSizeGuardFilter.MAX_CONTAINER_BYTES from 12 MB to
# 13 MB. The B-11 target sends exactly 12,582,913 bytes (12 MB + 1) with a
# 10 MB file part; at 12 MB the guard rejects it, at 13 MB the request reaches
# the service and is accepted, so the target must fail while mutated. The trap
# always restores the file and the final git diff must be empty.
set -euo pipefail
cd "$(dirname "$0")/.."

guard=src/main/java/com/sfs/security/UploadSizeGuardFilter.java
original=$(mktemp)
cp "$guard" "$original"
restore() {
    cp "$original" "$guard"
    rm -f "$original"
}
trap restore EXIT

sed -i 's/MAX_CONTAINER_BYTES = 12L \* 1024 \* 1024/MAX_CONTAINER_BYTES = 13L * 1024 * 1024/' "$guard"
if ! grep -q 'MAX_CONTAINER_BYTES = 13L \* 1024 \* 1024' "$guard"; then
    echo "MUTATION: could not raise the guard threshold"
    exit 2
fi

echo "MUTATION: guard threshold temporarily 13 MB; B-11 must be red"
set +e
./tools/mvn.cmd -q -Dtest='CleanupCRealHttpAcceptanceTest#b11GuardThresholdMutationTarget' test
mutated_status=$?
set -e
if [ "$mutated_status" -eq 0 ]; then
    echo "MUTATION: FAIL - B-11 survived the 13 MB mutation"
    exit 1
fi
echo "MUTATION: B-11 red as expected (maven exit $mutated_status)"

restore
trap - EXIT
if ! git diff --exit-code -- "$guard"; then
    echo "MUTATION: FAIL - guard was not restored byte-for-byte"
    exit 1
fi
echo "MUTATION: guard restored; src/main diff is 0"

echo "MUTATION: re-running B-11 at 12 MB (must be green)"
./tools/mvn.cmd -q -Dtest='CleanupCRealHttpAcceptanceTest#b11GuardThresholdMutationTarget' test
echo "MUTATION: PASS"
