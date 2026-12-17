#!/usr/bin/env bash
# Group by folder / Undo grouping in a real offscreen window, through ctl group-by-folder and ctl undo-grouping.
# Own state file, socket and user.home: a running Tabs is never touched. Needs the jar (mvn -q package -DskipTests) and Java 25.
# Usage: run-window.sh [jar]     exit 0 all passed, 1 a check failed, 2 Tabs did not start
HERE="$(cd "$(dirname "$0")" && pwd)"; ROOT="$HERE/../.."
JAR="$(cygpath -w "$(realpath "${1:-$ROOT/shade/fxterm-tabs.jar}")")"
OUT="$(mktemp -d)"; WOUT="$(cygpath -w "$OUT")"
trap 'rm -rf "$OUT"' EXIT
javac -d "$WOUT" -cp "$JAR" "$(cygpath -w "$HERE/WindowTest.java")" || { echo "HARNESS: compile failed"; exit 2; }
java -cp "$WOUT;$JAR" fxterm.tabs.WindowTest "$JAR"
