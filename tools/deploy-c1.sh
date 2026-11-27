#!/usr/bin/env bash
# P4-cleanup-C / C-1 deployment launcher.
#
# This is the "deployment script" layer: it starts the built jar as an
# independent JVM process with the deployment logging profile
# (tools/logback-c1.xml) and writes the startup log to $C1_LOG. It performs no
# container step (this host has no working Docker engine), which is recorded in
# docs/reviews/P4-cleanup-C-审计表.md.
#
# Usage:
#   C1_LOG=/abs/path/app.log tools/deploy-c1.sh [extra spring args...]
#
# The caller supplies SFS_MASTER_KEY (or omits it) exactly as a real deployment
# would; this script never reads, prints or invents a key.
set -u

ROOT=$(cd "$(dirname "$0")/.." && pwd)
JAVA="$ROOT/.tools/jdk-21/bin/java"
JAR="$ROOT/target/secure-file-system-0.1.0-SNAPSHOT.jar"

: "${C1_LOG:?C1_LOG must point at the startup log file}"
[ -x "$JAVA" ] || { echo "FATAL: missing $JAVA" >&2; exit 2; }
[ -f "$JAR" ] || { echo "FATAL: missing $JAR (run tools/mvn.cmd package first)" >&2; exit 2; }

# Java runs with the project root as cwd, so the logback URL stays relative and
# logback resolves the (MSYS) C1_LOG to a Windows path itself.
cd "$ROOT"
C1_LOG_WIN=$(cygpath -m "$C1_LOG" 2>/dev/null || printf '%s' "$C1_LOG")
mkdir -p "$ROOT/logs/deploy/tmp"
TMP_WIN=$(cygpath -m "$ROOT/logs/deploy/tmp")

exec "$JAVA" \
    -Dfile.encoding=UTF-8 \
    -Djava.io.tmpdir="$TMP_WIN" \
    -Dlogging.config=file:tools/logback-c1.xml \
    -Dc1.log="$C1_LOG_WIN" \
    -jar "$JAR" \
    --spring.main.banner-mode=off \
    "$@"
