#!/usr/bin/env bash
# PRP 000W: claude's options are read the way claude reads them, so a resume never sends the first prompt again.
# Usage: run.sh [jar]     exit 0 passed, 1 a check failed, 2 the harness did not work
HERE="$(cd "$(dirname "$0")" && pwd)"; ROOT="$HERE/../.."
JAR="$(cygpath -w "$(realpath "${1:-$ROOT/shade/fxterm-tabs.jar}")")"
OUT="$(mktemp -d)"; WOUT="$(cygpath -w "$OUT")"
trap 'rm -rf "$OUT"' EXIT
javac -d "$WOUT" -cp "$JAR" "$(cygpath -w "$HERE/ResumeArgsTest.java")" || { echo "HARNESS: compile failed"; exit 2; }
java -cp "$WOUT;$JAR" fxterm.tabs.ResumeArgsTest
