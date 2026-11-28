#!/usr/bin/env bash
# P5-0 C-fix verification: the PRODUCT default logback config (no -Dlogging.config)
# must keep startup failures free of stack frames, absolute paths and key material.
#
#   tools/verify-cleanup-c-fix.sh
#
# Acceptance (docs/reviews/P4-cleanup-C-fix-审计表.md):
#   5 invalid SFS_MASTER_KEY classes -> exit 1, frozen message exactly once,
#   0 stack frames, 0 path hits (jar:nested / drive absolute), 0 key echo;
#   a normal boot still emits the structured fields at root INFO.
#
# Evidence: docs/reviews/evidence/P4-cleanup-C-fix/default/{case}.log + summary.tsv
# Exit status: 0 only if every check passed.
set -u

ROOT=$(cd "$(dirname "$0")/.." && pwd)
cd "$ROOT"

JAVA="$ROOT/.tools/jdk-21/bin/java"
JAR="$ROOT/target/secure-file-system-0.1.0-SNAPSHOT.jar"
OUT="$ROOT/docs/reviews/evidence/P4-cleanup-C-fix/default"
FROZEN='SFS_MASTER_KEY is missing or invalid: expected Base64-encoded 32 bytes'
FAILED=0

say() { printf '%s\n' "$*"; }
ok()  { printf 'PASS  %s\n' "$*"; }
bad() { printf 'FAIL  %s\n' "$*" >&2; FAILED=1; }
die() { printf 'FATAL %s\n' "$*" >&2; exit 2; }

load_env() {
    [ -f "$ROOT/target/test-env.sh" ] || die "missing target/test-env.sh"
    set -a
    # shellcheck disable=SC1091
    . "$ROOT/target/test-env.sh"
    set +a
    [ -n "${SPRING_DATASOURCE_PASSWORD:-}" ] || die "SPRING_DATASOURCE_PASSWORD empty after target/test-env.sh"
}

need_jar() {
    [ -x "$JAVA" ] || die "missing $JAVA"
    [ -f "$JAR" ] || die "missing $JAR (run tools/mvn.cmd package)"
}

# The product run uses ONLY the packaged logback-spring.xml. Refuse to run if a
# logging config override sneaks in through an environment variable or argument.
assert_no_logging_override() {
    if [ -n "${LOGGING_CONFIG:-}" ] || [ -n "${JAVA_TOOL_OPTIONS:-}" ]; then
        die "LOGGING_CONFIG/JAVA_TOOL_OPTIONS must be empty for P5-0 C-fix"
    fi
}

run_case() {
    local name=$1 key=$2 log="$OUT/$1.log"
    rm -f "$log"
    if [ "$name" = "missing" ]; then
        ( unset SFS_MASTER_KEY
          "$JAVA" -Dfile.encoding=UTF-8 -jar "$JAR" --spring.main.banner-mode=off
        ) >"$log" 2>&1
    else
        ( export SFS_MASTER_KEY="$key"
          "$JAVA" -Dfile.encoding=UTF-8 -jar "$JAR" --spring.main.banner-mode=off
        ) >"$log" 2>&1
    fi
    return $?
}

assert_no_logging_override
load_env
need_jar

rm -rf "$OUT"
mkdir -p "$OUT"
printf 'case\texit_code\tfrozen_count\tstack_frames\tpath_hits\tkey_hits\tlogging_config_argv\tlog_file\tfrozen_line\n' > "$OUT/summary.tsv"

key31=$(printf 'A%.0s' $(seq 1 31) | base64 | tr -d '\r\n')
key33=$(printf 'A%.0s' $(seq 1 33) | base64 | tr -d '\r\n')

declare -A KEYS=(
    [missing]=""
    [blank]="   "
    [nonbase64]="not_base64_@@@"
    [short31]="$key31"
    [long33]="$key33"
)
CASES=(missing blank nonbase64 short31 long33)

for name in "${CASES[@]}"; do
    log="$OUT/$name.log"
    run_case "$name" "${KEYS[$name]}"
    rc=$?
    frozen=$(grep -cF "$FROZEN" "$log" 2>/dev/null || true)
    frames=$(grep -cE '^[[:space:]]+at ' "$log" 2>/dev/null || true)
    paths=$(grep -cE '(jar:nested|[A-Za-z]:[\\/])' "$log" 2>/dev/null || true)
    fline=$(grep -nF "$FROZEN" "$log" 2>/dev/null | head -1 | cut -d: -f1)
    if [ "$name" = "missing" ] || [ "$name" = "blank" ]; then
        keyhits="N/A"
    else
        keyhits=$(grep -cF "${KEYS[$name]}" "$log" 2>/dev/null || true)
    fi
    logging_argv=0

    printf '%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n' \
        "$name" "$rc" "$frozen" "$frames" "$paths" "$keyhits" "$logging_argv" \
        "${log#"$ROOT/"}" "${fline:-none}" >> "$OUT/summary.tsv"

    [ "$rc" -eq 1 ] || bad "C-fix $name expected exit 1, got $rc"
    [ "$frozen" = "1" ] || bad "C-fix $name frozen message count=$frozen (want 1)"
    [ "$frames" = "0" ] || bad "C-fix $name stack frames=$frames (want 0)"
    [ "$paths" = "0" ] || bad "C-fix $name path hits=$paths (want 0)"
    if [ "$keyhits" != "N/A" ]; then
        [ "$keyhits" = "0" ] || bad "C-fix $name key echoed $keyhits times"
    fi
    say "C-fix $name rc=$rc frozen=$frozen frames=$frames paths=$paths key_hits=$keyhits log=${log#"$ROOT/"}:${fline:-?}"
done

# Normal boot keeps the structured whitelist fields (root INFO, event_code=...).
NORMAL_LOG="$OUT/normal.log"
NORMAL_PORT=18099
rm -f "$NORMAL_LOG"
( export SFS_MASTER_KEY
  "$JAVA" -Dfile.encoding=UTF-8 -jar "$JAR" --spring.main.banner-mode=off \
      --server.port=$NORMAL_PORT
) >"$NORMAL_LOG" 2>&1 &
APP_PID=$!
healthy=0
for i in $(seq 1 60); do
    if [ "$(curl -s -o /dev/null -w '%{http_code}' "http://127.0.0.1:$NORMAL_PORT/health" 2>/dev/null)" = "200" ]; then healthy=1; break; fi
    sleep 1
done
if [ "$healthy" = "1" ]; then
    fields=$(grep -cE 'event_code=.* actor=.* resource=.* result=.* reason=.* duration_ms=.* http_status=.* \| ' "$NORMAL_LOG" 2>/dev/null || true)
    paths=$(grep -cE '(jar:nested|[A-Za-z]:[\\/])' "$NORMAL_LOG" 2>/dev/null || true)
    {
        printf 'normal_health=200\n'
        printf 'structured_lines=%s\n' "$fields"
        printf 'normal_path_hits=%s\n' "$paths"
        printf 'app_pid=%s\n' "$APP_PID"
    } > "$OUT/normal-check.txt"
    [ "$fields" -ge 1 ] || bad "C-fix normal boot: no structured log lines"
    [ "$paths" = "0" ] || bad "C-fix normal boot: path hits=$paths (want 0)"
    ok "C-fix normal boot: /health=200, structured_lines=$fields, path_hits=$paths"
else
    printf 'normal_health=timeout\n' > "$OUT/normal-check.txt"
    bad "C-fix normal boot did not become healthy"
fi
taskkill //F //T //PID "$APP_PID" >/dev/null 2>&1 || kill "$APP_PID" >/dev/null 2>&1 || true
wait "$APP_PID" 2>/dev/null || true

if [ "$FAILED" -eq 0 ]; then
    ok "P5-0 C-fix: five invalid-key classes + normal boot"
fi
exit "$FAILED"
