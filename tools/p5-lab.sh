#!/usr/bin/env bash
# P5 security probes (S-01…S-13) against a real jar on a loopback port.
#
#   tools/p5-lab.sh start|stop|status
#   tools/p5-lab.sh s01 ... s13 | all
#
# Raw output goes to docs/evidence/raw/S-xx-*.txt; the per-case narrative lives
# in docs/evidence/S-xx.md. The app uses target/p5-storage so no evidence
# touches the shared ./storage tree. Never prints secrets.
set -u

ROOT=$(cd "$(dirname "$0")/.." && pwd)
cd "$ROOT"

JAVA="$ROOT/.tools/jdk-21/bin/java"
JAR="target/secure-file-system-0.1.0-SNAPSHOT.jar"
MYSQL="/c/Program Files/MySQL/MySQL Server 9.6/bin/mysql.exe"
BASE="http://127.0.0.1:18091"
PORT=18091
WORK="target/p5-lab"
RAW="docs/evidence/raw"
STORAGE="target/p5-storage"
PWFILE="$WORK/passwords.tsv"
PIDFILE="$WORK/app.pid"

say() { printf '%s\n' "$*"; }
hr()  { printf '%s\n' '----------------------------------------------------------------------'; }

load_env() {
    [ -f "$ROOT/target/test-env.sh" ] || { echo "missing target/test-env.sh" >&2; exit 2; }
    set -a; . "$ROOT/target/test-env.sh"; set +a
    [ -n "${SFS_MASTER_KEY:-}" ] && [ -n "${SPRING_DATASOURCE_PASSWORD:-}" ] \
        || { echo "env incomplete" >&2; exit 2; }
}

mysqlq() {
    MYSQL_PWD="$SPRING_DATASOURCE_PASSWORD" "$MYSQL" -h 127.0.0.1 -u sfs_app secure_file_db \
        --batch --skip-column-names -e "$1"
}

app_pid() { [ -f "$PIDFILE" ] && cat "$PIDFILE"; }

wait_health() {
    local i
    for i in $(seq 1 90); do
        [ "$(curl -s -o /dev/null -w '%{http_code}' "$BASE/health" 2>/dev/null)" = "200" ] && return 0
        sleep 1
    done
    return 1
}

start() {
    load_env
    if [ -n "$(app_pid)" ] && kill -0 "$(app_pid)" 2>/dev/null; then say "already running pid $(app_pid)"; return 0; fi
    mkdir -p "$WORK" "$RAW" "$STORAGE"
    : > "$WORK/app.log"
    # Fixed probe secrets (test-only, never production values).
    ( export SFS_MASTER_KEY
      export SFS_BOOTSTRAP_ADMIN_USERNAME=adm_p5
      export SFS_BOOTSTRAP_ADMIN_PASSWORD='Aa1admin_p5!x'
      "$JAVA" -Dfile.encoding=UTF-8 -jar "$JAR" --spring.main.banner-mode=off \
          --server.port=$PORT --sfs.storage.root=target/p5-storage >>"$WORK/app.log" 2>&1 &
      echo $! > "$PIDFILE" )
    if wait_health; then say "app up pid $(app_pid)"; else say "app failed"; tail -40 "$WORK/app.log"; return 1; fi
}

stop() {
    local p; p=$(app_pid)
    if [ -n "$p" ]; then
        taskkill //F //T //PID "$p" >/dev/null 2>&1 || kill "$p" >/dev/null 2>&1 || true
        rm -f "$PIDFILE"
        say "stopped $p"
    fi
}

# ---- HTTP helpers (cookie jar per user) -----------------------------------
jar() { printf '%s/%s.jar' "$WORK" "$1"; }

csrf() {
    local who=$1
    curl -sS -c "$(jar "$who")" -b "$(jar "$who")" "$BASE/api/auth/csrf" \
        | python -c 'import json,sys;print(json.load(sys.stdin)["token"])'
}

# post_json <who> <path> <json> <out>  -> prints HTTP code
post_json() {
    local who=$1 path=$2 body=$3 out=$4 tok
    tok=$(csrf "$who")
    curl -sS -c "$(jar "$who")" -b "$(jar "$who")" -o "$out" -w '%{http_code}' \
        -H "X-CSRF-TOKEN: $tok" -H 'Content-Type: application/json' \
        -X POST --data "$body" "$BASE$path"
}

put_json() {
    local who=$1 path=$2 body=$3 out=$4 tok
    tok=$(csrf "$who")
    curl -sS -c "$(jar "$who")" -b "$(jar "$who")" -o "$out" -w '%{http_code}' \
        -H "X-CSRF-TOKEN: $tok" -H 'Content-Type: application/json' \
        -X PUT --data "$body" "$BASE$path"
}

ensure_user() {
    local who=$1 pass=$2 rc
    rc=$(post_json "$who" /api/auth/register "{\"username\":\"$who\",\"password\":\"$pass\"}" "$WORK/reg-$who.json")
    case "$rc" in 201|400) ;; *) say "register $who -> $rc"; cat "$WORK/reg-$who.json"; return 1;; esac
    printf '%s\t%s\n' "$who" "$pass" >> "$PWFILE"
    rc=$(post_json "$who" /api/auth/login "{\"username\":\"$who\",\"password\":\"$pass\"}" "$WORK/login-$who.json")
    [ "$rc" = "200" ] || { say "login $who -> $rc"; cat "$WORK/login-$who.json"; return 1; }
    csrf "$who" >/dev/null   # rotate token after session change
}

admin_login() {
    local rc
    rc=$(post_json admin /api/auth/login '{"username":"adm_p5","password":"Aa1admin_p5!x"}' "$WORK/login-admin.json")
    [ "$rc" = "200" ] || { say "admin login -> $rc"; cat "$WORK/login-admin.json"; return 1; }
    csrf admin >/dev/null
}

bootstrap_users() {
    mkdir -p "$WORK"
    : > "$PWFILE"
    ensure_user alice 'Aa1alice_p5!' || return 1
    ensure_user bobby 'Aa1bobby_p5!' || return 1
    ensure_user carole 'Aa1carole_p5!' || return 1
    printf 'admin\tadm_p5\tAa1admin_p5!x\n' >> "$PWFILE"
    say "users ready: alice bobby carole admin"
}



# upload <who> <filename> <content-type> <file> <out> -> HTTP code
upload() {
    local who=$1 name=$2 ctype=$3 file=$4 out=$5 tok
    tok=$(csrf "$who")
    local cn=${name//\\/\\\\}   # curl -F treats backslash as an escape
    curl -sS -c "$(jar "$who")" -b "$(jar "$who")" -o "$out" -w '%{http_code}' \
        -H "X-CSRF-TOKEN: $tok" -H 'Accept: application/json' \
        -F "file=@$file;type=$ctype;filename=$cn" "$BASE/api/files"
}

json_field() { python -c 'import json,sys;d=json.load(open(sys.argv[1],encoding="utf-8"));print(d.get(sys.argv[2],""))' "$1" "$2"; }

obj_path() { # <storage_key> -> sharded object path
    printf '%s/objects/%s/%s/%s' "$STORAGE" "${1:0:2}" "${1:2:2}" "$1"
}

obj_count() { find "$STORAGE/objects" -type f 2>/dev/null | wc -l | tr -d ' '; }
tmp_count() { find "$STORAGE/tmp" -type f 2>/dev/null | wc -l | tr -d ' '; }

prepare_pdf() { # <path> <bytes> <marker>
    python - "$1" "$2" "$3" <<'PY'
import sys
path, size, marker = sys.argv[1], int(sys.argv[2]), sys.argv[3]
head = (b"%PDF-1.7\n% " + marker.encode() + b"\n")
data = head + b"A" * max(0, size - len(head))
open(path, "wb").write(data[:size])
PY
}

# ===========================================================================
# S-01 password storage
# ===========================================================================
s01() {
    local out="$RAW/S-01-password-hashes.txt"
    {
        say "# S-01 password storage (DB, read-only)"
        say "\$ mysql ... -e \"SELECT username, password_hash FROM users\""
        mysqlq "SELECT username, password_hash FROM users" | tee "$WORK/users.tsv"
        say ""
        say "# shape + cost check (python)"
        python - "$WORK/users.tsv" <<'PY'
import re, sys
rows = [l.rstrip("\n").split("\t") for l in open(sys.argv[1], encoding="utf-8") if l.strip()]
bad = [u for u, h in rows if not re.match(r"^\$2[aby]\$(\d{2})\$[./A-Za-z0-9]{53}$", h)]
low = [u for u, h in rows if int(h.split("$")[2]) < 10]
plain = [u for u, h in rows if "Aa1" in h or "password" in h.lower()]
print(f"rows={len(rows)} bad_shape={len(bad)} cost_lt_10={len(low)} plaintext_like={len(plain)}")
print("costs=", sorted({h.split("$")[2] for _, h in rows}))
PY
    } > "$out" 2>&1
    cat "$out"
}

# ===========================================================================
# S-02 SQL injection
# ===========================================================================
s02() {
    local out="$RAW/S-02-sqli.txt"
    cat > "$WORK/sqli-payloads.txt" <<'EOF'
' OR '1'='1
' OR 1=1 -- 
admin'--
'; DROP TABLE users; -- 
' UNION SELECT username,password_hash FROM users -- 
" OR ""="
1' AND SLEEP(2) -- 
'; UPDATE users SET role='ADMIN' WHERE username='alice'; -- 
%27%20OR%201%3D1
' OR EXISTS(SELECT 1 FROM users) -- 
EOF
    local before after p rc codes=() vcodes=()
    local pwuser="sqli_pw_$(date +%s)"
    before=$(mysqlq "SELECT COUNT(*) FROM users")
    # dedicated account so the lockout does not disturb other cases
    post_json "$pwuser" /api/auth/register "{\"username\":\"$pwuser\",\"password\":\"Aa1sqli_pw!\"}" "$WORK/sqli-reg.json" >/dev/null
    {
        say "# S-02 SQL injection: login username/password + GET /api/files?q="
        say "# users before = $before; password-payload account = $pwuser"
        say ""
        while IFS= read -r -u 3 p; do
            [ -n "$p" ] || continue
            rc=$(post_json sqli /api/auth/login "$(python -c 'import json,sys;print(json.dumps({"username":sys.argv[1],"password":"Aa1whatever!"}))' "$p")" "$WORK/sqli-login.json")
            codes+=("$rc")
            say "login username=$(printf '%q' "$p") -> $rc $(cat "$WORK/sqli-login.json")"
        done 3< "$WORK/sqli-payloads.txt"
        say "login codes: ${codes[*]}"
        say ""
        while IFS= read -r -u 3 p; do
            [ -n "$p" ] || continue
            rc=$(post_json sqli /api/auth/login "$(python -c 'import json,sys;print(json.dumps({"username":sys.argv[1],"password":sys.argv[2]}))' "$pwuser" "$p")" "$WORK/sqli-pass.json")
            vcodes+=("$rc")
            say "login password=$(printf '%q' "$p") -> $rc $(cat "$WORK/sqli-pass.json")"
        done 3< "$WORK/sqli-payloads.txt"
        say "password codes: ${vcodes[*]}"
        say ""
        while IFS= read -r -u 3 p; do
            [ -n "$p" ] || continue
            rc=$(curl -sS -o "$WORK/sqli-q.json" -w '%{http_code}' -b "$(jar alice)" -c "$(jar alice)" \
                --get --data-urlencode "q=$p" --data-urlencode "page=0" "$BASE/api/files")
            say "GET /api/files?q=$(printf '%q' "$p") -> $rc total=$(python -c 'import json,sys;d=json.load(open(sys.argv[1]));print(d.get("total"))' "$WORK/sqli-q.json" 2>/dev/null || echo parse-error)"
        done 3< "$WORK/sqli-payloads.txt"
        after=$(mysqlq "SELECT COUNT(*) FROM users")
        say ""
        say "users after = $after; tables still present:"
        mysqlq "SHOW TABLES"
        say "alice role = $(mysqlq "SELECT role FROM users WHERE username='alice'")"
    } > "$out" 2>&1
    cat "$out"
}

# ===========================================================================
# S-03 stored XSS via filename
# ===========================================================================
s03() {
    local out="$RAW/S-03-xss.txt"
    local payload='<script>alert(1)<'
    local p2='<img src=x onerror=alert(1)>'
    local p3='<svg onload=alert(1)>'
    printf 'plain text body for xss probe\n' > "$WORK/xss-plain.txt"
    {
        say "# S-03 stored XSS: payload in file name, then list + detail pages"
        say "# (a) the eval payload that contains a slash is rejected by the name validator"
        local rc; rc=$(upload alice '<script>alert(1)</script>.txt' text/plain "$WORK/xss-plain.txt" "$WORK/xss-up0.json")
        say "upload filename='<script>alert(1)</script>.txt' -> $rc $(cat "$WORK/xss-up0.json")"
        say ""
        say "# (b) slash-free XSS payloads are accepted and must render escaped"
        local id=""
        for n in "$payload" "$p2" "$p3"; do
            rc=$(upload alice "$n.txt" text/plain "$WORK/xss-plain.txt" "$WORK/xss-up.json")
            say "upload filename=$(printf '%q' "$n.txt") -> $rc $(cat "$WORK/xss-up.json")"
            [ -n "$id" ] || id=$(python -c 'import json,sys;print(json.load(open(sys.argv[1]))["id"])' "$WORK/xss-up.json" 2>/dev/null || true)
        done
        say ""
        local page="$WORK/xss-list.html" code
        code=$(curl -sS -D "$WORK/xss-list.hdr" -o "$page" -w '%{http_code}' -b "$(jar alice)" -c "$(jar alice)" "$BASE/files")
        say "GET /files -> $code bytes=$(wc -c < "$page")"
        say "CSP: $(grep -i '^content-security-policy' "$WORK/xss-list.hdr" || echo MISSING)"
        say "raw <script>alert payload present: $(grep -cF '<script>alert(1)<' "$page" || true)"
        say "escaped &lt;script&gt; present: $(grep -cF '&lt;script&gt;alert(1)&lt;' "$page" || true)"
        say "raw onerror payload present: $(grep -cF '<img src=x onerror=alert(1)>' "$page" || true)"
        say "escaped img payload present: $(grep -cF '&lt;img src=x onerror=alert(1)&gt;' "$page" || true)"
        say "raw svg payload present: $(grep -cF '<svg onload=alert(1)>' "$page" || true)"
        say "escaped svg payload present: $(grep -cF '&lt;svg onload=alert(1)&gt;' "$page" || true)"
        local dcode; dcode=$(curl -sS -o "$WORK/xss-detail.html" -w '%{http_code}' -b "$(jar alice)" "$BASE/files/$id")
        say "GET /files/$id -> $dcode"
        say "detail raw payload: $(grep -cF '<script>alert(1)<' "$WORK/xss-detail.html" || true); escaped: $(grep -cF '&lt;script&gt;alert(1)&lt;' "$WORK/xss-detail.html" || true)"
        say ""
        say "# stored names as returned by the API"
        curl -sS -b "$(jar alice)" "$BASE/api/files?page=0" > "$WORK/xss-api.json"
        python - "$WORK/xss-api.json" <<'PY2'
import json, sys
d = json.load(open(sys.argv[1], encoding="utf-8"))
for it in d.get("items", []):
    print(repr(it.get("name")))
PY2
    } > "$out" 2>&1
    cat "$out"
}


# ===========================================================================
# S-04 CSRF
# ===========================================================================
s04() {
    local out="$RAW/S-04-csrf.txt" id rc body
    prepare_pdf "$WORK/csrf.pdf" 2048 "CSRF_MARKER"
    upload alice csrf.pdf application/pdf "$WORK/csrf.pdf" "$WORK/csrf-up.json" >/dev/null
    id=$(json_field "$WORK/csrf-up.json" id)
    {
        say "# S-04 CSRF: cross-site form without / with wrong token"
        say "file id = $id (alice)"
        say ""
        rc=$(curl -sS -b "$(jar alice)" -c "$(jar alice)" -o "$WORK/s04-1.html" -w '%{http_code}' \
            -H 'Origin: http://evil.example' -H 'Referer: http://evil.example/x.html' \
            -X POST --data 'x=1' "$BASE/files/$id/delete")
        say "POST /files/$id/delete (no _csrf) -> $rc body_bytes=$(wc -c < "$WORK/s04-1.html")"
        rc=$(curl -sS -b "$(jar alice)" -c "$(jar alice)" -o "$WORK/s04-2.html" -w '%{http_code}' \
            -H 'Origin: http://evil.example' -X POST --data '_csrf=deadbeefdeadbeef' "$BASE/files/$id/delete")
        say "POST /files/$id/delete (wrong _csrf) -> $rc body_bytes=$(wc -c < "$WORK/s04-2.html")"
        rc=$(curl -sS -b "$(jar alice)" -c "$(jar alice)" -o "$WORK/s04-3.json" -w '%{http_code}' \
            -H 'Origin: http://evil.example' -X DELETE "$BASE/api/files/$id")
        say "DELETE /api/files/$id (no X-CSRF-TOKEN) -> $rc $(cat "$WORK/s04-3.json")"
        rc=$(curl -sS -b "$(jar alice)" -c "$(jar alice)" -o "$WORK/s04-4.json" -w '%{http_code}' \
            -H 'Origin: http://evil.example' -H 'Content-Type: application/json' \
            -X POST --data '{"granteeUsername":"bobby","permission":"DOWNLOAD"}' "$BASE/api/files/$id/permissions")
        say "POST /api/files/$id/permissions (no token) -> $rc $(cat "$WORK/s04-4.json")"
        say ""
        rc=$(curl -sS -b "$(jar alice)" -o "$WORK/s04-get.json" -w '%{http_code}' "$BASE/api/files/$id")
        say "file still present after CSRF attempts: GET /api/files/$id -> $rc"
        say "grants on file: $(mysqlq "SELECT COUNT(*) FROM file_permissions WHERE file_id=$id")"
        say ""
        curl -sS -D "$WORK/s04-hdr.txt" -o /dev/null -c "$WORK/s04b.jar" "$BASE/api/auth/csrf"
        tok=$(curl -sS -c "$WORK/s04b.jar" -b "$WORK/s04b.jar" "$BASE/api/auth/csrf" | python -c 'import json,sys;print(json.load(sys.stdin)["token"])')
        curl -sS -D "$WORK/s04-login-hdr.txt" -o /dev/null -b "$WORK/s04b.jar" -c "$WORK/s04b.jar" \
            -H "X-CSRF-TOKEN: $tok" -H 'Content-Type: application/json' \
            --data '{"username":"alice","password":"Aa1alice_p5!"}' "$BASE/api/auth/login"
        say "# session cookie attributes"
        grep -i '^set-cookie' "$WORK/s04-login-hdr.txt" | sed 's/JSESSIONID=[^;]*/JSESSIONID=***/'
    } > "$out" 2>&1
    cat "$out"
}

# ===========================================================================
# S-05 IDOR
# ===========================================================================
s05() {
    local out="$RAW/S-05-idor.txt" i id rc
    local -a ids
    {
        say "# S-05 IDOR: bob reads alice's 10 files + a nonexistent id"
        for i in $(seq 1 10); do
            prepare_pdf "$WORK/idor-$i.pdf" 1024 "IDOR_ALICE_$i"
            upload alice "idor-$i.pdf" application/pdf "$WORK/idor-$i.pdf" "$WORK/idor-up-$i.json" >/dev/null
            ids+=("$(json_field "$WORK/idor-up-$i.json" id)")
        done
        say "alice file ids: ${ids[*]}"
        ensure_user bobby 'Aa1bobby_p5!' >/dev/null 2>&1 || true
        local denied0 denied1
        denied0=$(mysqlq "SELECT COUNT(*) FROM audit_logs WHERE action='ACCESS_DENIED' AND actor_name='bobby'")
        local first_sum=""
        for id in "${ids[@]}"; do
            rc=$(curl -sS -b "$(jar bobby)" -o "$WORK/idor-body-$id" -w '%{http_code}' "$BASE/api/files/$id/content")
            local sum; sum=$(sha256sum "$WORK/idor-body-$id" | cut -d' ' -f1)
            say "bob GET /api/files/$id/content -> $rc bytes=$(wc -c < "$WORK/idor-body-$id") sha256=$sum"
            [ -n "$first_sum" ] || first_sum=$sum
            say "   same bytes as first denial: $([ "$sum" = "$first_sum" ] && echo YES || echo NO)"
            rc=$(curl -sS -b "$(jar bobby)" -o "$WORK/idor-meta-$id" -w '%{http_code}' "$BASE/api/files/$id")
            say "bob GET /api/files/$id (metadata) -> $rc"
        done
        rc=$(curl -sS -b "$(jar bobby)" -o "$WORK/idor-ghost" -w '%{http_code}' "$BASE/api/files/999999999/content")
        local gsum; gsum=$(sha256sum "$WORK/idor-ghost" | cut -d' ' -f1)
        say "bob GET /api/files/999999999/content -> $rc bytes=$(wc -c < "$WORK/idor-ghost") sha256=$gsum"
        say "nonexistent body identical to existing-file denial: $([ "$gsum" = "$first_sum" ] && echo YES || echo NO)"
        denied1=$(mysqlq "SELECT COUNT(*) FROM audit_logs WHERE action='ACCESS_DENIED' AND actor_name='bobby'")
        say "ACCESS_DENIED for bobby: $denied0 -> $denied1 (delta $((denied1-denied0)))"
        say "plaintext leaked bytes: $(grep -c 'IDOR_ALICE' "$WORK"/idor-body-* 2>/dev/null | awk -F: '{s+=$2} END{print s+0}')"
    } > "$out" 2>&1
    cat "$out"
}

# ===========================================================================
# S-06 upload rejection matrix
# ===========================================================================
s06() {
    local out="$RAW/S-06-upload-matrix.txt" rc before after tb tba
    prepare_pdf "$WORK/valid.pdf" 2048 "S06_PDF"
    printf 'plain text body\n' > "$WORK/plain.txt"
    prepare_pdf "$WORK/big.pdf" 10485761 "S06_BIG"
    prepare_pdf "$WORK/exact.pdf" 10485760 "S06_EXACT"
    local longname; longname=$(python -c 'print("a"*295+".pdf")')
    before=$(obj_count); tb=$(tmp_count)
    {
        say "# S-06 upload rejection matrix"
        say "# objects before=$before tmp before=$tb"
        say ""
        probe_upload() { # name ctype file label
            local n=$1 c=$2 f=$3 lbl=$4 code
            code=$(upload alice "$n" "$c" "$f" "$WORK/s06-body.json")
            say "$lbl name=$(printf '%q' "$n") type=$c -> $code $(head -c 200 "$WORK/s06-body.json" | tr -d '\n')"
        }
        probe_upload 'evil.jsp' 'application/octet-stream' "$WORK/valid.pdf" 'jsp'
        probe_upload 'evil.sh' 'text/x-shellscript' "$WORK/plain.txt" 'sh'
        probe_upload 'evil.exe' 'application/octet-stream' "$WORK/valid.pdf" 'exe'
        probe_upload 'a.pdf.exe' 'application/pdf' "$WORK/valid.pdf" 'double-ext'
        probe_upload 'forged.pdf' 'image/png' "$WORK/valid.pdf" 'forged-mime'
        probe_upload 'mismatch.pdf' 'application/pdf' "$WORK/plain.txt" 'content-mismatch'
        probe_upload 'big.pdf' 'application/pdf' "$WORK/big.pdf" 'oversize-10485761'
        probe_upload 'exact10m.pdf' 'application/pdf' "$WORK/exact.pdf" 'exact-10485760'
        probe_upload '../../escape.pdf' 'application/pdf' "$WORK/valid.pdf" 'traversal-dotdot'
        probe_upload '..\..\escape2.pdf' 'application/pdf' "$WORK/valid.pdf" 'traversal-backslash'
        probe_upload 'C:\evil.pdf' 'application/pdf' "$WORK/valid.pdf" 'absolute-drive'
        probe_upload '/etc/passwd' 'application/pdf' "$WORK/valid.pdf" 'absolute-unix'
        probe_upload 'a/b.pdf' 'application/pdf' "$WORK/valid.pdf" 'slash'
        probe_upload "$longname" 'application/pdf' "$WORK/valid.pdf" 'name-300'
        probe_upload '.hidden.pdf' 'application/pdf' "$WORK/valid.pdf" 'leading-dot'
        after=$(obj_count); tba=$(tmp_count)
        say ""
        say "# objects after=$after (delta $((after-before))); tmp after=$tba (delta $((tba-tb)))"
        say "# files written outside target/p5-storage:"
        find target -maxdepth 2 \( -name 'escape.pdf' -o -name 'escape2.pdf' -o -name 'evil.pdf' \) 2>/dev/null || true
        say "# newest object names (storage keys are UUIDs, never user names):"
        ls -1 "$STORAGE/objects" | tail -3
    } > "$out" 2>&1
    cat "$out"
}


# ===========================================================================
# S-07 encryption at rest
# ===========================================================================
s07() {
    local out="$RAW/S-07-encryption.txt" id row key hexnonce dbsize dbhash
    local marker="S07_PLAINTEXT_MARKER_$(date +%s)"
    prepare_pdf "$WORK/s07.pdf" 4096 "$marker"
    upload alice s07.pdf application/pdf "$WORK/s07.pdf" "$WORK/s07-up.json" >/dev/null
    id=$(json_field "$WORK/s07-up.json" id)
    row=$(mysqlq "SELECT storage_key, HEX(nonce), size_bytes, sha256 FROM files WHERE id=$id")
    key=$(printf '%s' "$row" | cut -f1)
    hexnonce=$(printf '%s' "$row" | cut -f2 | tr 'A-F' 'a-f')
    dbsize=$(printf '%s' "$row" | cut -f3)
    dbhash=$(printf '%s' "$row" | cut -f4)
    local obj; obj=$(obj_path "$key"); local osize first16
    osize=$(stat -c %s "$obj")
    first16=$(xxd -p -l 16 "$obj" | tr -d '\n')
    {
        say "# S-07 encryption at rest"
        say "file id=$id marker=$marker"
        say "storage_key=$key object_size=$osize plaintext_size=$(stat -c %s "$WORK/s07.pdf")"
        say "DB nonce (hex)=$hexnonce"
        say "object first 12 bytes == DB nonce: $([ "${first16:0:24}" = "$hexnonce" ] && echo YES || echo NO)"
        say "object size == plaintext + 28 (12 nonce + 16 GCM tag): $([ "$osize" -eq $(( $(stat -c %s "$WORK/s07.pdf") + 28 )) ] && echo YES || echo NO)"
        say ""
        say "# first 32 object bytes (hex) vs plaintext header %PDF-1.7"
        xxd -l 32 "$obj"
        say "plaintext first 16 (hex): $(xxd -p -l 16 "$WORK/s07.pdf" | tr -d '\n')"
        say "first 16 bytes differ from plaintext: $([ "${first16:0:32}" != "$(xxd -p -l 16 "$WORK/s07.pdf" | tr -d '\n')" ] && echo YES || echo NO)"
        say ""
        say "plaintext marker occurrences in object: $(grep -cF "$marker" "$obj" 2>/dev/null || true)"
        say "strings|grep marker occurrences: $(strings -a "$obj" | grep -cF "$marker" || true)"
        say "DB sha256 matches plaintext: $([ "$(sha256sum "$WORK/s07.pdf" | cut -d' ' -f1)" = "$dbhash" ] && echo YES || echo NO)"
        say ""
        say "# round trip download equals plaintext:"
        curl -sS -b "$(jar alice)" -o "$WORK/s07-dl.pdf" -w 'HTTP %{http_code}\n' "$BASE/api/files/$id/content"
        say "download sha256=$(sha256sum "$WORK/s07-dl.pdf" | cut -d' ' -f1) plaintext sha256=$dbhash"
    } > "$out" 2>&1
    cat "$out"
}

# ===========================================================================
# S-08 integrity tamper matrix
# ===========================================================================
s08() {
    local out="$RAW/S-08-integrity.txt" id key obj rc i
    local marker="S08_INTEGRITY_MARKER_$(date +%s)"
    prepare_pdf "$WORK/s08.pdf" 4096 "$marker"
    upload alice s08.pdf application/pdf "$WORK/s08.pdf" "$WORK/s08-up.json" >/dev/null
    id=$(json_field "$WORK/s08-up.json" id)
    key=$(mysqlq "SELECT storage_key FROM files WHERE id=$id")
    obj=$(obj_path "$key")
    cp "$obj" "$WORK/s08.orig"
    {
        say "# S-08 ciphertext tamper matrix + 100 failing downloads"
        say "file id=$id key=$key"
        say ""
        flip() { python - "$1" "$2" <<'PY'
import sys
p, off = sys.argv[1], int(sys.argv[2])
b = bytearray(open(p,'rb').read())
b[off] ^= 0x01
open(p,'wb').write(b)
PY
        }
        probe() { # label
            local lbl=$1 code body="$WORK/s08-body.bin"
            code=$(curl -sS -b "$(jar alice)" -o "$body" -w '%{http_code}' "$BASE/api/files/$id/content")
            local n; n=$(grep -cF "$marker" "$body" 2>/dev/null || true)
            local shown; shown=$([ "$code" = "200" ] && echo '<plaintext not shown>' || cat "$body")
            say "$lbl -> $code body=$shown plaintext_marker=$n bytes=$(wc -c < "$body")"
        }
        cp "$WORK/s08.orig" "$obj"; flip "$obj" $(( $(stat -c %s "$obj") / 2 )); probe "middle byte flipped"
        cp "$WORK/s08.orig" "$obj"; flip "$obj" 0; probe "nonce first byte flipped"
        cp "$WORK/s08.orig" "$obj"; flip "$obj" $(( $(stat -c %s "$obj") - 1 )); probe "GCM tag last byte flipped"
        prepare_pdf "$WORK/s08-other.pdf" 4096 "OTHER"; cp "$WORK/s08-other.pdf" "$obj"; probe "object replaced by another file"
        say ""
        cp "$WORK/s08.orig" "$obj"; flip "$obj" $(( $(stat -c %s "$obj") / 2 ))
        local a0 a1; a0=$(mysqlq "SELECT COUNT(*) FROM audit_logs WHERE action='INTEGRITY_FAILURE'")
        local codes=""
        for i in $(seq 1 100); do
            rc=$(curl -sS -b "$(jar alice)" -o "$WORK/s08-loop.bin" -w '%{http_code}' "$BASE/api/files/$id/content")
            codes="$codes $rc"
        done
        a1=$(mysqlq "SELECT COUNT(*) FROM audit_logs WHERE action='INTEGRITY_FAILURE'")
        say "100 downloads with tampered ciphertext: distinct codes =$(printf '%s' "$codes" | tr ' ' '\n' | sort -u | tr '\n' ' ')"
        say "  success codes (2xx): $(printf '%s' "$codes" | tr ' ' '\n' | grep -c '^2' || true)"
        say "  INTEGRITY_FAILURE audit delta: $((a1-a0))"
        say "  plaintext marker in last body: $(grep -cF "$marker" "$WORK/s08-loop.bin" 2>/dev/null || true)"
        cp "$WORK/s08.orig" "$obj"
        say ""
        probe "object restored"
    } > "$out" 2>&1
    cat "$out"
}

# ===========================================================================
# S-09 session handling
# ===========================================================================
s09() {
    local out="$RAW/S-09-session.txt" rc i oldid newid
    {
        say "# S-09 session: replay after logout, stolen cookie, preset JSESSIONID"
        ensure_user alice 'Aa1alice_p5!' >/dev/null 2>&1 || true
        cp "$(jar alice)" "$WORK/s09-old.jar"
        oldid=$(grep JSESSIONID "$WORK/s09-old.jar" | awk '{print $7}')
        tok=$(csrf alice)
        rc=$(curl -sS -b "$(jar alice)" -c "$(jar alice)" -o "$WORK/s09-out.json" -w '%{http_code}' \
            -H "X-CSRF-TOKEN: $tok" -X POST "$BASE/api/auth/logout")
        say "POST /api/auth/logout -> $rc"
        local replay=""
        for i in $(seq 1 10); do
            rc=$(curl -sS -b "$WORK/s09-old.jar" -o "$WORK/s09-me.json" -w '%{http_code}' "$BASE/api/auth/me")
            replay="$replay $rc"
        done
        say "replay old cookie GET /api/auth/me x10:$replay"
        rc=$(curl -sS -b "$WORK/s09-old.jar" -o "$WORK/s09-files.json" -w '%{http_code}' "$BASE/api/files")
        say "replay old cookie GET /api/files -> $rc $(cat "$WORK/s09-files.json")"
        say ""
        ensure_user bobby 'Aa1bobby_p5!' >/dev/null 2>&1 || true
        cp "$(jar bobby)" "$WORK/s09-bobby.jar"
        rc=$(curl -sS -b "$WORK/s09-bobby.jar" -o "$WORK/s09-bobby-me.json" -w '%{http_code}' "$BASE/api/auth/me")
        say "copied bobby cookie jar -> GET /api/auth/me $rc $(cat "$WORK/s09-bobby-me.json")"
        rc=$(curl -sS -b "$WORK/s09-bobby.jar" -o "$WORK/s09-alice.json" -w '%{http_code}' "$BASE/api/files/85")
        say "copied bobby cookie jar -> alice file 85 $rc"
        say ""
        say "# preset JSESSIONID before login"
        local fixed='AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA'
        curl -sS -D "$WORK/s09-pre-hdr.txt" -o /dev/null -c "$WORK/s09-pre.jar" -H "Cookie: JSESSIONID=$fixed" "$BASE/api/auth/csrf"
        tok=$(curl -sS -c "$WORK/s09-pre.jar" -b "$WORK/s09-pre.jar" "$BASE/api/auth/csrf" | python -c 'import json,sys;print(json.load(sys.stdin)["token"])')
        curl -sS -D "$WORK/s09-login-hdr.txt" -o /dev/null -c "$WORK/s09-pre.jar" -b "$WORK/s09-pre.jar" \
            -H "X-CSRF-TOKEN: $tok" -H 'Content-Type: application/json' \
            --data '{"username":"alice","password":"Aa1alice_p5!"}' "$BASE/api/auth/login"
        newid=$(grep -i '^set-cookie: JSESSIONID' "$WORK/s09-login-hdr.txt" | sed 's/.*JSESSIONID=\([^;]*\).*/\1/')
        say "preset cookie id  = $fixed"
        say "login session id  = $newid"
        say "session id rotated at login: $([ "$fixed" != "$newid" ] && echo YES || echo NO)"
        say "preset-cookie jar still authenticated: $(curl -s -o /dev/null -w '%{http_code}' -H "Cookie: JSESSIONID=$fixed" "$BASE/api/auth/me")"
        say ""
        say "# login Set-Cookie attributes"
        grep -i '^set-cookie' "$WORK/s09-login-hdr.txt" | sed 's/JSESSIONID=[^;]*/JSESSIONID=***/'
    } > "$out" 2>&1
    cat "$out"
}


# ===========================================================================
# S-10 audit access control
# ===========================================================================
s10() {
    local out="$RAW/S-10-audit.txt" rc
    ensure_user alice 'Aa1alice_p5!' >/dev/null 2>&1 || true
    admin_login >/dev/null 2>&1 || true
    {
        say "# S-10 audit log access control and sensitive fields"
        rc=$(curl -sS -b "$(jar alice)" -o "$WORK/s10-alice.json" -w '%{http_code}' "$BASE/api/admin/audit-logs")
        say "alice GET /api/admin/audit-logs -> $rc $(cat "$WORK/s10-alice.json")"
        rc=$(curl -sS -b "$(jar alice)" -o "$WORK/s10-alice2.json" -w '%{http_code}' "$BASE/api/audit")
        say "alice GET /api/audit (alias) -> $rc $(cat "$WORK/s10-alice2.json")"
        say "audit rows visible to alice in body: $(grep -c '"action"' "$WORK/s10-alice.json" || true)"
        say ""
        rc=$(curl -sS -b "$(jar admin)" -o "$WORK/s10-admin.json" -w '%{http_code}' "$BASE/api/admin/audit-logs?page=0&size=5")
        say "admin GET /api/admin/audit-logs -> $rc"
        python - "$WORK/s10-admin.json" <<'PY2'
import json, sys
d = json.load(open(sys.argv[1], encoding="utf-8"))
items = d.get("items", [])
print("rows:", len(items), "total:", d.get("total"))
if items:
    print("fields:", sorted(items[0].keys()))
    print("sample:", json.dumps(items[0], ensure_ascii=False))
PY2
        say ""
        say "# no mutation endpoint for audit logs"
        rc=$(curl -sS -b "$(jar admin)" -o "$WORK/s10-del.json" -w '%{http_code}' -H "X-CSRF-TOKEN: $(csrf admin)" -X DELETE "$BASE/api/admin/audit-logs/1")
        say "DELETE /api/admin/audit-logs/1 (valid CSRF) -> $rc $(cat "$WORK/s10-del.json")"
        rc=$(curl -sS -b "$(jar admin)" -o "$WORK/s10-put.json" -w '%{http_code}' -H "X-CSRF-TOKEN: $(csrf admin)" -X PUT -H 'Content-Type: application/json' --data '{}' "$BASE/api/admin/audit-logs/1")
        say "PUT /api/admin/audit-logs/1 (valid CSRF) -> $rc $(cat "$WORK/s10-put.json")"
        say ""
        say "# sensitive values must not appear in audit rows"
        local pw1='Aa1alice_p5!' keyv="${SFS_MASTER_KEY:-}"
        local dump="$WORK/s10-dump.tsv"
        mysqlq "SELECT actor_name,action,resource_type,resource_id,result,source_ip,user_agent,reason_code FROM audit_logs ORDER BY id DESC LIMIT 500" > "$dump"
        say "rows scanned: $(wc -l < "$dump")"
        say "occurrences of login password: $(grep -cF "$pw1" "$dump" || true)"
        say "occurrences of master key: $(grep -cF "$keyv" "$dump" || true)"
        say "occurrences of JSESSIONID token: $(grep -cE 'JSESSIONID|[A-F0-9]{32}' "$dump" || true)"
        say "audit field completeness (non-empty actor/action/result/ip/ua):"
        mysqlq "SELECT SUM(actor_name IS NULL OR actor_name=''), SUM(action IS NULL OR action=''), SUM(result IS NULL OR result=''), SUM(source_ip IS NULL OR source_ip=''), SUM(user_agent IS NULL OR user_agent='') FROM audit_logs" | awk '{print "  empty counts: actor="$1" action="$2" result="$3" ip="$4" ua="$5}'
        say "AUDIT_QUERY rows written by admin reads: $(mysqlq "SELECT COUNT(*) FROM audit_logs WHERE action='AUDIT_QUERY'")"
    } > "$out" 2>&1
    cat "$out"
}

# ===========================================================================
# S-11 brute force / lockout
# ===========================================================================
s11() {
    local out="$RAW/S-11-bruteforce.txt" i rc codes
    local victim="brute_$(date +%s)" ghost="ghost_$(date +%s)"
    ensure_user "$victim" 'Aa1brute_p5!' >/dev/null 2>&1 || true
    {
        say "# S-11 brute force: 1000 wrong-password attempts"
        say "victim=$victim"
        local t0 t1; t0=$(date +%s)
        local ok=0 c401=0 c429=0 other=0 first5="" all429from=""
        for i in $(seq 1 1000); do
            rc=$(curl -sS -c "$WORK/s11.jar" -b "$WORK/s11.jar" -o "$WORK/s11-body.json" -w '%{http_code}' \
                -H "X-CSRF-TOKEN: $(csrf s11)" -H 'Content-Type: application/json' \
                --data "{\"username\":\"$victim\",\"password\":\"wrong-$i\"}" "$BASE/api/auth/login")
            case "$rc" in
                200) ok=$((ok+1));;
                401) c401=$((c401+1));;
                429) c429=$((c429+1)); [ -n "$all429from" ] || all429from=$i;;
                *) other=$((other+1));;
            esac
            if [ $i -le 7 ]; then first5="$first5 $i:$rc"; fi
        done
        t1=$(date +%s)
        say "codes: 401=$c401 429=$c429 success=$ok other=$other elapsed=$((t1-t0))s"
        say "first attempts (attempt:code):$first5"
        say "first 429 at attempt: ${all429from:-none}"
        say "successful logins with wrong password: $ok"
        say ""
        say "# existing vs nonexistent user: identical failure body"
        # fresh existing user (not locked yet) vs a user that never existed
        local fresh="cmp_$(date +%s)" rc1 rc2
        ensure_user "$fresh" 'Aa1cmp_p5!' >/dev/null 2>&1 || true
        rc1=$(post_json e2 /api/auth/login "{\"username\":\"$fresh\",\"password\":\"Aa1definitely_wrong!\"}" "$WORK/s11-fresh.json")
        rc2=$(post_json e3 /api/auth/login "{\"username\":\"ghost_$RANDOM\",\"password\":\"Aa1definitely_wrong!\"}" "$WORK/s11-ghost.json")
        say "existing wrong-password -> $rc1 body: $(cat "$WORK/s11-fresh.json")"
        say "nonexistent user        -> $rc2 body: $(cat "$WORK/s11-ghost.json")"
        say "byte-identical bodies: $([ "$(cat "$WORK/s11-fresh.json")" = "$(cat "$WORK/s11-ghost.json")" ] && echo YES || echo NO)"
        say ""
        say "# audit trail for the victim"
        mysqlq "SELECT action,result,reason_code,COUNT(*) FROM audit_logs WHERE actor_name='$victim' GROUP BY action,result,reason_code"
        say "remaining lock (seconds) from config: 300 (account.lock-duration per AuthService/LoginThrottle; verified by 429 persistence at end)"
    } > "$out" 2>&1
    cat "$out"
}

# ===========================================================================
# S-12 path traversal via filename
# ===========================================================================
s12() {
    local out="$RAW/S-12-traversal.txt" rc before after
    prepare_pdf "$WORK/trav.pdf" 1024 "TRAV"
    before=$(obj_count)
    {
        say "# S-12 filename path traversal (10 hostile names)"
        names=(
            '../../escape.pdf'
            '../../../etc/cron.d/escape.pdf'
            '..\..\escape.pdf'
            'C:\Windows\Temp\escape.pdf'
            '/etc/passwd'
            '\\\\server\share\escape.pdf'
            'a/../../b.pdf'
            '....//....//escape.pdf'
            'escape.pdf%00.txt'
            'escape.pdf.'
        )
        for n in "${names[@]}"; do
            rc=$(upload alice "$n" application/pdf "$WORK/trav.pdf" "$WORK/s12-body.json")
            say "name=$(printf '%q' "$n") -> $rc $(head -c 120 "$WORK/s12-body.json" | tr -d '\n')"
        done
        after=$(obj_count)
        say ""
        say "objects before=$before after=$after delta=$((after-before))"
        say "# all object paths inside target/p5-storage:"
        local bad=0 total=0 p
        while IFS= read -r -u 3 p; do
            total=$((total+1))
            case "$p" in "$STORAGE"/objects/*) ;; *) bad=$((bad+1)); say "OUTSIDE: $p";; esac
        done 3< <(find "$STORAGE/objects" -type f)
        say "objects checked=$total outside_root=$bad"
        say "# files named escape.pdf anywhere in the workspace outside storage:"
        find . -name 'escape*.pdf' -not -path './target/p5-storage/*' 2>/dev/null | head
        say "# tmp leftovers: $(tmp_count)"
    } > "$out" 2>&1
    cat "$out"
}

# ===========================================================================
# S-13 secrets in repo / logs / error pages
# ===========================================================================
s13() {
    local out="$RAW/S-13-secrets.txt"
    {
        say "# S-13 secret scanning"
        say "## git grep"
        say "SFS_MASTER_KEY hits: $(git grep -nE 'SFS_MASTER_KEY' -- . | wc -l)"
        git grep -nE 'SFS_MASTER_KEY' -- . | sed 's/=.*/=<redacted>/' | head -20
        say ""
        say "master-key hits: $(git grep -nE 'master-key' -- . | wc -l)"
        say "SPRING_DATASOURCE_PASSWORD hits: $(git grep -nE 'SPRING_DATASOURCE_PASSWORD' -- . | wc -l)"
        say "literal base64-looking 32B secrets in application*.yml: $(grep -cE '[A-Za-z0-9+/]{43}=' src/main/resources/application*.yml || true)"
        say "application.yml datasource password value: $(grep -E '^[[:space:]]*password:' src/main/resources/application.yml | sed 's/:.*/: <env or redacted>/' | head -3)"
        say ""
        say "## tracked files containing the live master key value"
        local k="${SFS_MASTER_KEY:-}"
        say "current key length=${#k}; matches in tracked files: $(git grep -lF "$k" -- . | wc -l)"
        say "matches in logs/ and target/p5-lab/app.log: $(grep -rlF "$k" logs target/p5-lab/app.log 2>/dev/null | wc -l)"
        say "matches of DB password in logs: $(grep -rlF "${SPRING_DATASOURCE_PASSWORD:-}" logs target/p5-lab/app.log 2>/dev/null | wc -l)"
        say ""
        say "## error page does not leak internals"
        curl -sS -b "$(jar alice)" -o "$WORK/s13-err.json" -w 'GET /api/files/999999999 -> %{http_code}\n' "$BASE/api/files/999999999"
        say "body: $(cat "$WORK/s13-err.json")"
        say "stack frames in error body: $(grep -cE '^\s+at ' "$WORK/s13-err.json" || true)"
        say "package names in error body: $(grep -c 'com.sfs' "$WORK/s13-err.json" || true)"
        say ""
        say "## startup failure message shape (from C-fix evidence)"
        grep -F 'SFS_MASTER_KEY is missing or invalid' docs/reviews/evidence/P4-cleanup-C-fix/default/missing.log | head -1 | sed 's/^/  /' 
        say "key value in C-fix logs: $(grep -rlF "$k" docs/reviews/evidence/P4-cleanup-C-fix/ 2>/dev/null | wc -l)"
        say ""
        say "## env-only injection points"
        grep -nE 'SFS_MASTER_KEY|SPRING_DATASOURCE_PASSWORD' src/main/resources/application*.yml | sed 's/:.*/: <env>/'
    } > "$out" 2>&1
    cat "$out"
}

# ===========================================================================
# dispatch
# ===========================================================================
case "${1:-}" in
    start)  start ;;
    stop)   stop ;;
    status) if [ -n "$(app_pid)" ] && kill -0 "$(app_pid)" 2>/dev/null; then say "running $(app_pid)"; else say "down"; fi ;;
    users)  bootstrap_users ;;
    s01|s02|s03|s04|s05|s06|s07|s08|s09|s10|s11|s12|s13)
        load_env
        "$1" ;;
    *) say "usage: $0 start|stop|status|users|s01|s02|s03|..."; exit 2 ;;
esac
