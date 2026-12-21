#!/usr/bin/env bash
# The colour picker and what a colour does, in a real offscreen window, through ctl:
# Own state file, socket and user.home: a running Tabs is never touched. Needs the jar and Java 25.
# Usage: run-colours.sh [jar] [folder for pictures]     exit 0 all passed, 1 a check failed, 2 Tabs did not start
HERE="$(cd "$(dirname "$0")" && pwd)"; ROOT="$HERE/../.."
JAR="$(cygpath -w "$(realpath "${1:-$ROOT/shade/fxterm-tabs.jar}")")"
OUT="$(mktemp -d)"; WOUT="$(cygpath -w "$OUT")"
trap 'rm -rf "$OUT"' EXIT
javac -d "$WOUT" -cp "$JAR" "$(cygpath -w "$HERE/TwoLevelWindowTest.java")" "$(cygpath -w "$HERE/ColoursTest.java")" || { echo "HARNESS: compile failed"; exit 2; }
java -cp "$WOUT;$JAR" fxterm.tabs.ColoursTest "$JAR" ${2:+"$(cygpath -w "$2")"}
