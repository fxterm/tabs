#!/usr/bin/env bash
# PRP 0018: sessions of another CLAUDE_CONFIG_DIR are found, remembered and woken with their folder.
# Usage: run.sh [jar]     exit 0 passed, 1 a check failed, 2 the harness did not work
HERE="$(cd "$(dirname "$0")" && pwd)"; ROOT="$HERE/../.."
JAR="$(cygpath -w "$(realpath "${1:-$ROOT/shade/fxterm-tabs.jar}")")"
OUT="$(mktemp -d)"; WOUT="$(cygpath -w "$OUT")"; HOMETMP="$(mktemp -d)"
trap 'rm -rf "$OUT" "$HOMETMP"' EXIT
javac -d "$WOUT" -cp "$JAR" "$(cygpath -w "$HERE/ClaudeHomesTest.java")" || { echo "HARNESS: compile failed"; exit 2; }
java -Duser.home="$(cygpath -w "$HOMETMP")" -cp "$WOUT;$JAR" fxterm.tabs.ClaudeHomesTest
