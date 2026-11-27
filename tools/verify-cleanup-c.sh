#!/usr/bin/env bash
# P4-cleanup-C deployment verification.
#
#   tools/verify-cleanup-c.sh c1   # deploy script + 5 invalid SFS_MASTER_KEY classes
#   tools/verify-cleanup-c.sh c2   # real Edge (headless) DOM as bob on /files/{aliceId}
#   tools/verify-cleanup-c.sh c3   # host rolling log logs/sfs.log (1MB x 3), token grep
#   tools/verify-cleanup-c.sh all  # c1 then c2 then c3
#
# Environment facts this script assumes (also recorded in the audit table):
#   * no working Docker engine on this host -> JVM process, not a container;
#   * no Chrome -> Microsoft Edge (channel msedge) is used for C-2;
#   * JDK 21 is .tools/jdk-21, Maven repo is .m2repo (tools/mvn.cmd);
#   * DB/master-key values come from target/test-env.sh (never printed).
#
# Exit status: 0 only if every requested check passed.
set -u

ROOT=$(cd "$(dirname "$0")/.." && pwd)
cd "$ROOT"

JAVA="$ROOT/.tools/jdk-21/bin/java"
JAR="$ROOT/target/secure-file-system-0.1.0-SNAPSHOT.jar"
DEPLOY="$ROOT/logs/deploy"
EVID="$ROOT/docs/reviews/evidence/P4-cleanup-C"
FROZEN='SFS_MASTER_KEY is missing or invalid: expected Base64-encoded 32 bytes'

MODE=${1:-all}
FAILED=0

say()  { printf '%s\n' "$*"; }
ok()   { printf 'PASS  %s\n' "$*"; }
bad()  { printf 'FAIL  %s\n' "$*" >&2; FAILED=1; }
die()  { printf 'FATAL %s\n' "$*" >&2; exit 2; }

APP_PID=""
EDGE_PID=""
cleanup() {
    if [ -n "$EDGE_PID" ]; then
        taskkill //F //T //PID "$EDGE_PID" >/dev/null 2>&1 || kill "$EDGE_PID" >/dev/null 2>&1 || true
        EDGE_PID=""
    fi
    if [ -n "$APP_PID" ]; then
        taskkill //F //T //PID "$APP_PID" >/dev/null 2>&1 || kill "$APP_PID" >/dev/null 2>&1 || true
        APP_PID=""
    fi
}
trap cleanup EXIT INT TERM

need_jar() {
    [ -x "$JAVA" ] || die "missing $JAVA"
    [ -f "$JAR" ] || die "missing $JAR (run tools/mvn.cmd package)"
}

load_env() {
    [ -f "$ROOT/target/test-env.sh" ] || die "missing target/test-env.sh"
    set -a
    # shellcheck disable=SC1091
    . "$ROOT/target/test-env.sh"
    set +a
    [ -n "${SFS_MASTER_KEY:-}" ] || die "SFS_MASTER_KEY empty after target/test-env.sh"
    [ -n "${SPRING_DATASOURCE_PASSWORD:-}" ] || die "SPRING_DATASOURCE_PASSWORD empty after target/test-env.sh"
}

json_get() {
    python -c 'import json,sys; print(json.load(sys.stdin).get(sys.argv[1],""))' "$1"
}

wait_health() {
    local base=$1 i
    for i in $(seq 1 60); do
        [ "$(curl -s -o /dev/null -w '%{http_code}' "$base/health" 2>/dev/null)" = "200" ] && return 0
        sleep 1
    done
    return 1
}

# ---------------------------------------------------------------------------
# C-1: deployment launcher + five invalid SFS_MASTER_KEY classes.
# ---------------------------------------------------------------------------
run_c1() {
    need_jar
    local out="$EVID/c1"
    rm -rf "$out"
    mkdir -p "$out"
    printf 'case\texit_code\tfrozen_count\tstack_frames\tpath_hits\tkey_hits\tlog_file\tfrozen_line\n' > "$out/summary.tsv"

    local cases=(missing blank nonbase64 short31 long33)
    local key31 key33
    key31=$(printf 'A%.0s' $(seq 1 31) | base64 | tr -d '\r\n')
    key33=$(printf 'A%.0s' $(seq 1 33) | base64 | tr -d '\r\n')

    local name key rc log frozen frames paths keyhits fline
    for name in "${cases[@]}"; do
        case "$name" in
            missing)   key="" ;;
            blank)     key="   " ;;
            nonbase64) key="not_base64_@@@" ;;
            short31)   key="$key31" ;;
            long33)    key="$key33" ;;
        esac
        log="$out/$name.log"
        rm -f "$log" "$out/$name.stdout"

        if [ "$name" = "missing" ]; then
            ( unset SFS_MASTER_KEY; C1_LOG="$log" "$ROOT/tools/deploy-c1.sh" ) >"$out/$name.stdout" 2>&1
        else
            ( export SFS_MASTER_KEY="$key"; C1_LOG="$log" "$ROOT/tools/deploy-c1.sh" ) >"$out/$name.stdout" 2>&1
        fi
        rc=$?

        frozen=$(grep -cF "$FROZEN" "$log" 2>/dev/null || true)
        frames=$(grep -cE '^[[:space:]]+at ' "$log" 2>/dev/null || true)
        paths=$(grep -cE '(jar:nested|[A-Za-z]:[\\/])' "$log" 2>/dev/null || true)
        fline=$(grep -nF "$FROZEN" "$log" 2>/dev/null | head -1 | cut -d: -f1)
        if [ "$name" = "missing" ] || [ "$name" = "blank" ]; then
            keyhits="N/A"
        else
            keyhits=$(grep -cF "$key" "$log" 2>/dev/null || true)
        fi

        printf '%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n' \
            "$name" "$rc" "$frozen" "$frames" "$paths" "$keyhits" "${log#"$ROOT/"}" "${fline:-none}" \
            >> "$out/summary.tsv"

        [ "$rc" -eq 1 ] || bad "C-1 $name expected exit 1, got $rc"
        [ "$frozen" = "1" ] || bad "C-1 $name frozen message count=$frozen (want 1)"
        [ "$frames" = "0" ] || bad "C-1 $name stack frames=$frames (want 0)"
        [ "$paths" = "0" ] || bad "C-1 $name path hits=$paths (want 0)"
        if [ "$keyhits" != "N/A" ]; then
            [ "$keyhits" = "0" ] || bad "C-1 $name key echoed $keyhits times"
        fi
        say "C-1 $name rc=$rc frozen=$frozen frames=$frames paths=$paths key_hits=$keyhits log=${log#"$ROOT/"}:${fline:-?}"
    done

    if [ "$FAILED" -eq 0 ]; then ok "C-1 five invalid-key classes"; fi
}

# ---------------------------------------------------------------------------
# HTTP helpers (real sessions; CSRF header X-CSRF-TOKEN as SecurityConfig).
# ---------------------------------------------------------------------------
csrf_token() {
    curl -s -c "$1" -b "$1" "$2/api/auth/csrf" | json_get token
}

register_user() {
    local base=$1 jar=$2 user=$3 pass=$4 body=$5
    local tok code
    tok=$(csrf_token "$jar" "$base")
    code=$(curl -s -b "$jar" -c "$jar" -o "$body" -w '%{http_code}' \
        -H "X-CSRF-TOKEN: $tok" -H 'Content-Type: application/json' \
        -d "{\"username\":\"$user\",\"password\":\"$pass\"}" "$base/api/auth/register")
    [ "$code" = "201" ] || [ "$code" = "409" ] || { grep -q '用户名已被使用' "$body" 2>/dev/null && return 0; cat "$body"; die "register $user -> HTTP $code"; }
    return 0
}

login_user() {
    local base=$1 jar=$2 user=$3 pass=$4 body=$5
    local tok code
    tok=$(csrf_token "$jar" "$base")
    code=$(curl -s -b "$jar" -c "$jar" -o "$body" -w '%{http_code}' \
        -H "X-CSRF-TOKEN: $tok" -H 'Content-Type: application/json' \
        -d "{\"username\":\"$user\",\"password\":\"$pass\"}" "$base/api/auth/login")
    [ "$code" = "200" ] || { cat "$body"; die "login $user -> HTTP $code"; }
    return 0
}

# ---------------------------------------------------------------------------
# C-2: real Edge (headless) + Playwright over CDP, bob opens alice's file.
# ---------------------------------------------------------------------------
run_c2() {
    need_jar
    load_env
    local port=${C2_PORT:-18080}
    local base="http://127.0.0.1:$port"
    local out="$EVID/c2"
    local work="$DEPLOY/c2"
    local edge="${EDGE_BIN:-/c/Program Files (x86)/Microsoft/Edge/Application/msedge.exe}"
    local node_bin="${NODE_BIN:-node}"
    local pw="${PW_CORE:-$ROOT/.tmp/pw/node_modules/playwright-core}"
    local cdp_port=${C2_CDP_PORT:-9336}
    local alice=c2alice bob=c2bob
    local alice_pass='C2pass123' bob_pass='C2pass123'

    rm -rf "$out" "$work"
    mkdir -p "$out" "$work" "$DEPLOY/c2-storage" "$work/access"
    : > "$ROOT/logs/app.log" 2>/dev/null || true
    [ -f "$edge" ] || die "Edge not found: $edge (set EDGE_BIN)"
    [ -d "$pw" ] || die "playwright-core not found: $pw (npm install --prefix .tmp/pw playwright-core@1.56.1)"

    [ "$(curl -s -o /dev/null -w '%{http_code}' "$base/health" 2>/dev/null)" = "200" ] \
        && die "port $port already serving /health; stop that process first"

    export SFS_STORAGE_ROOT="$(cygpath -m "$DEPLOY/c2-storage")"
    mkdir -p "$DEPLOY/tmp"
    "$JAVA" -Dfile.encoding=UTF-8 -Djava.io.tmpdir="$(cygpath -m "$DEPLOY/tmp")" -jar "$JAR" \
        --server.port="$port" \
        --server.tomcat.accesslog.enabled=true \
        --server.tomcat.accesslog.directory="$(cygpath -w "$work/access" 2>/dev/null || echo "$work/access")" \
        --server.tomcat.accesslog.prefix=access \
        --server.tomcat.accesslog.suffix=.log \
        --server.tomcat.accesslog.file-date-format= \
        --server.tomcat.accesslog.buffered=false \
        >"$work/app-stdout.log" 2>&1 &
    APP_PID=$!
    wait_health "$base" || { tail -40 "$work/app-stdout.log"; die "app did not become healthy on $port"; }

    local jar_alice="$work/alice.cookies" jar_bob="$work/bob.cookies"
    rm -f "$jar_alice" "$jar_bob"

    register_user "$base" "$jar_alice" "$alice" "$alice_pass" "$out/register-alice.json"
    login_user    "$base" "$jar_alice" "$alice" "$alice_pass" "$out/login-alice.json"
    register_user "$base" "$jar_bob"   "$bob"   "$bob_pass"   "$out/register-bob.json"

    printf 'P4-cleanup-C C-2 alice payload\n%s\n' "$(date -Iseconds)" > "$work/alice-note.txt"
    local tok code id
    local sample_win
    sample_win=$(cygpath -m "$work/alice-note.txt")
    tok=$(csrf_token "$jar_alice" "$base")
    code=$(curl -s -b "$jar_alice" -c "$jar_alice" -o "$out/upload.json" -w '%{http_code}' \
        -H "X-CSRF-TOKEN: $tok" \
        -F "file=@$sample_win;type=text/plain;filename=alice-note.txt" \
        "$base/api/files")
    [ "$code" = "201" ] || { cat "$out/upload.json"; die "upload -> HTTP $code"; }
    id=$(json_get id < "$out/upload.json")
    [ -n "$id" ] || die "upload response has no id"
    say "C-2 alice upload id=$id"

    local profile="$work/edge-profile"
    mkdir -p "$profile"
    "$edge" \
        --headless=new --no-sandbox --disable-gpu --disable-dev-shm-usage \
        --disable-breakpad --disable-crash-reporter --no-first-run \
        --no-default-browser-check --disable-extensions \
        --remote-debugging-port="$cdp_port" \
        --user-data-dir="$(cygpath -w "$profile" 2>/dev/null || echo "$profile")" \
        about:blank >"$work/edge-stdout.log" 2>&1 &
    EDGE_PID=$!

    local i
    for i in $(seq 1 40); do
        curl -s "http://127.0.0.1:$cdp_port/json/version" >/dev/null 2>&1 && break
        sleep 1
    done
    curl -s "http://127.0.0.1:$cdp_port/json/version" >/dev/null 2>&1 \
        || { tail -30 "$work/edge-stdout.log"; die "Edge CDP did not start on $cdp_port"; }
    say "C-2 Edge CDP: $(curl -s "http://127.0.0.1:$cdp_port/json/version" | json_get Browser)"

    CDP_URL="http://127.0.0.1:$cdp_port" \
    LOGIN_URL="$base/login" \
    TARGET_URL="$base/files/$id" \
    OUT_DIR="$(cygpath -m "$out" 2>/dev/null || echo "$out")" \
    USERNAME="$bob" \
    PASSWORD="$bob_pass" \
    FROZEN="文件不存在或无权访问" \
    PW_CORE="$(cygpath -m "$pw" 2>/dev/null || echo "$pw")" \
    "$node_bin" "$ROOT/tools/c2-browser.js"
    local nrc=$?
    [ "$nrc" -eq 0 ] || bad "C-2 browser probe exit $nrc"

    # Access log line proves a real HTTP 403 for the exact target path.
    local access="$work/access/access.log"
    [ -f "$access" ] || access=$(ls "$work/access"/*.log 2>/dev/null | head -1)
    if [ -n "${access:-}" ] && [ -f "$access" ]; then
        grep -F "GET /files/$id HTTP/1.1\" 403" "$access" > "$out/access-403.txt" || true
        if [ -s "$out/access-403.txt" ]; then
            ok "C-2 access log 403: $(head -1 "$out/access-403.txt")"
        else
            bad "C-2 access log has no 403 line for /files/$id"
        fi
    else
        bad "C-2 access log missing under $work/access"
    fi

    if [ -f "$out/result.json" ]; then
        say "C-2 result: $(python -c 'import json,sys; r=json.load(open(sys.argv[1], encoding="utf-8")); print("pass=%s status=%s frozen=%s" % (r["pass"], r["status"], r["checks"]["frozenCount"]))' "$out/result.json")"
    else
        bad "C-2 result.json missing"
    fi

    cleanup
}

# ---------------------------------------------------------------------------
# C-3: deployment rolling host log (logging.file.name=logs/sfs.log, 1MB x 3).
# ---------------------------------------------------------------------------
run_c3() {
    need_jar
    load_env
    local port=${C3_PORT:-18081}
    local base="http://127.0.0.1:$port"
    local logs="$ROOT/logs"
    local log="$logs/sfs.log"
    local work="$DEPLOY/c3"
    local storage="$DEPLOY/c3-storage"
    local user=c3alice pass='C3pass123'
    local pattern='storageKey|storage_key|marker|SFS_MASTER_KEY|口令'

    [ "$(curl -s -o /dev/null -w '%{http_code}' "$base/health" 2>/dev/null)" = "200" ] \
        && die "port $port already serving /health; stop that process first"

    rm -rf "$work" "$storage"
    mkdir -p "$work" "$storage"
    rm -f "$logs"/sfs.log "$logs"/sfs.log.*.gz

    export SFS_STORAGE_ROOT="$(cygpath -m "$storage")"
    mkdir -p "$DEPLOY/tmp"
    "$JAVA" -Dfile.encoding=UTF-8 \
        -Djava.io.tmpdir="$(cygpath -m "$DEPLOY/tmp")" \
        -Dlogging.file.name="$(cygpath -m "$log" 2>/dev/null || echo "$log")" \
        -Dlogging.config=file:tools/logback-c3.xml \
        -jar "$JAR" \
        --server.port="$port" \
        --logging.level.org.springframework.security=DEBUG \
        --logging.level.org.springframework.web=DEBUG \
        --logging.level.org.springframework.web.servlet=DEBUG \
        >"$work/app-stdout.log" 2>&1 &
    APP_PID=$!
    wait_health "$base" || { tail -40 "$work/app-stdout.log"; die "app did not become healthy on $port"; }
    say "C-3 app up; log=$log"

    local jar="$work/client.cookies"
    rm -f "$jar"
    register_user "$base" "$jar" "$user" "$pass" "$work/register.json"
    login_user    "$base" "$jar" "$user" "$pass" "$work/login.json"

    printf 'P4-cleanup-C C-3 payload %s\n' "$(date -Iseconds)" > "$work/payload.txt"
    local tok code id
    local payload_win
    payload_win=$(cygpath -m "$work/payload.txt")
    tok=$(csrf_token "$jar" "$base")
    code=$(curl -s -b "$jar" -c "$jar" -o "$work/upload.json" -w '%{http_code}' \
        -H "X-CSRF-TOKEN: $tok" \
        -F "file=@$payload_win;type=text/plain;filename=c3-payload.txt" \
        "$base/api/files")
    [ "$code" = "201" ] || { cat "$work/upload.json"; die "upload -> HTTP $code"; }
    id=$(json_get id < "$work/upload.json")
    say "C-3 upload id=$id"

    code=$(curl -s -b "$jar" -o "$work/download-before.bin" -w '%{http_code}' "$base/api/files/$id/content")
    [ "$code" = "200" ] || die "download before tamper -> HTTP $code"
    say "C-3 download before tamper -> 200 ($(stat -c %s "$work/download-before.bin") bytes)"

    local object
    object=$(find "$storage/objects" -type f | head -1)
    [ -n "$object" ] || die "no stored object under $storage/objects"
    python - "$object" <<'PY'
import sys
path = sys.argv[1]
data = bytearray(open(path, 'rb').read())
data[len(data) // 2] ^= 0xFF
open(path, 'wb').write(data)
PY
    say "C-3 tampered object: ${object#"$ROOT/"}"

    code=$(curl -s -b "$jar" -o "$work/download-tampered.json" -w '%{http_code}' "$base/api/files/$id/content")
    [ "$code" = "409" ] || die "download after tamper -> HTTP $code (expected 409)"
    say "C-3 download after tamper -> 409: $(cat "$work/download-tampered.json")"

    # Drive real traffic until three 1 MB archives exist (rotation proof).
    local i=0 archives=0
    while :; do
        archives=$(find "$logs" -maxdepth 1 -name 'sfs.log.*.gz' | wc -l)
        [ "$archives" -ge 3 ] && break
        [ "$i" -ge 6000 ] && break
        local k
        for k in $(seq 1 25); do
            curl -s -b "$jar" -o /dev/null "$base/api/files"
        done
        i=$((i + 25))
    done
    sleep 2
    archives=$(find "$logs" -maxdepth 1 -name 'sfs.log.*.gz' | wc -l)
    say "C-3 requests=$i archives=$archives"

    local total_lines=0 total_hits=0 master_hits db_hits f lines hits
    {
        printf 'file\tbytes\tlines\tforbidden_hits\n'
        for f in "$logs/sfs.log" "$logs"/sfs.log.*.gz; do
            [ -e "$f" ] || continue
            if [ "${f##*.}" = "gz" ]; then
                lines=$(gzip -cd "$f" | wc -l)
                hits=$(gzip -cd "$f" | grep -cE "$pattern" || true)
            else
                lines=$(wc -l < "$f")
                hits=$(grep -cE "$pattern" "$f" || true)
            fi
            total_lines=$((total_lines + lines))
            total_hits=$((total_hits + hits))
            printf '%s\t%s\t%s\t%s\n' "${f#"$ROOT/"}" "$(stat -c %s "$f")" "$lines" "$hits"
        done
    } > "$work/grep-summary.tsv"
    cat "$work/grep-summary.tsv"

    master_hits=$( { for f in "$logs/sfs.log" "$logs"/sfs.log.*.gz; do [ -e "$f" ] || continue; case "$f" in *.gz) gzip -cd "$f";; *) cat "$f";; esac; done; } | grep -cF "$SFS_MASTER_KEY" || true)
    db_hits=$( { for f in "$logs/sfs.log" "$logs"/sfs.log.*.gz; do [ -e "$f" ] || continue; case "$f" in *.gz) gzip -cd "$f";; *) cat "$f";; esac; done; } | grep -cF "$SPRING_DATASOURCE_PASSWORD" || true)

    say "C-3 files=$(find "$logs" -maxdepth 1 -name 'sfs.log*' | wc -l) lines=$total_lines forbidden=$total_hits master_key_hits=$master_hits db_password_hits=$db_hits"

    [ "$archives" -ge 3 ] || bad "C-3 only $archives rotated archives (want >=3)"
    [ "$total_hits" = "0" ] || bad "C-3 forbidden token hits=$total_hits"
    [ "$master_hits" = "0" ] || bad "C-3 master key value hits=$master_hits"
    [ "$db_hits" = "0" ] || bad "C-3 DB password value hits=$db_hits"

    if [ "$FAILED" -eq 0 ]; then ok "C-3 rolling log token scan"; fi
    cleanup
}

case "$MODE" in
    c1) run_c1 ;;
    c2) run_c2 ;;
    c3) run_c3 ;;
    all) run_c1; run_c2; run_c3 ;;
    *) die "usage: $0 {c1|c2|c3|all}" ;;
esac

if [ "$FAILED" -ne 0 ]; then
    say "RESULT: FAIL"
    exit 1
fi
say "RESULT: PASS"
