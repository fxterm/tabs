#!/usr/bin/env bash
# PRP 0019: the sessions view (RunLog, last session, asleep now, stale tabs, restore).
# Starts an offscreen Tabs on its own state file and control socket, with user.home in a temp folder: a running Tabs is never touched. No window is shown.
# Usage: run.sh [jar]     exit 0 all passed, 1 a check failed, 2 Tabs did not start
HERE="$(cd "$(dirname "$0")" && pwd)"; ROOT="$HERE/../.."
JAR="$(cygpath -w "$(realpath "${1:-$ROOT/shade/fxterm-tabs.jar}")")"
OUT="$(mktemp -d)"; WOUT="$(cygpath -w "$OUT")"
trap 'rm -rf "$OUT"' EXIT
javac -d "$WOUT" -cp "$JAR" "$(cygpath -w "$HERE/SessionsTest.java")" "$(cygpath -w "$HERE/Pictures.java")" || { echo "HARNESS: compile failed"; exit 2; }
# run.sh [jar] pictures <folder>: only the pictures on invented data, no checks
if [ "$2" = "pictures" ]; then java -cp "$WOUT;$JAR" fxterm.tabs.Pictures "$JAR" "$(cygpath -w "$3")"; exit $?; fi
java -cp "$WOUT;$JAR" fxterm.tabs.SessionsTest "$JAR"
