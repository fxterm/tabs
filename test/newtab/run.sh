#!/usr/bin/env bash
# PRP 0019: the new-tab popup (rows and their order, filtering, a typed path, Enter, F2, Esc, the setting).
# Starts an offscreen Tabs on its own state file and control socket, with user.home in a temp folder: a running Tabs is never touched. No window is shown.
# Usage: run.sh [jar]     exit 0 all passed, 1 a check failed, 2 Tabs did not start
HERE="$(cd "$(dirname "$0")" && pwd)"; ROOT="$HERE/../.."
JAR="$(cygpath -w "$(realpath "${1:-$ROOT/shade/fxterm-tabs.jar}")")"
# temp folders live inside the worktree (never at a drive top level); the test deletes its own
mkdir -p "$ROOT/target/t"; export NEWTAB_TMP="${NEWTAB_TMP:-$(cygpath -w "$(realpath "$ROOT/target/t")")}"
OUT="$(mktemp -d)"; WOUT="$(cygpath -w "$OUT")"
trap 'rm -rf "$OUT"' EXIT
javac -d "$WOUT" -cp "$JAR" "$(cygpath -w "$HERE/NewTabTest.java")" || { echo "HARNESS: compile failed"; exit 2; }
java -cp "$WOUT;$JAR" fxterm.tabs.NewTabTest "$JAR" "${2:-}"
