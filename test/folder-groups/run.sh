#!/usr/bin/env bash
# The sidebar's "group by folder": which tabs go under which label, and what the label says (FolderGroups, folder paths only).
# The source under test is compiled fresh together with the test; no jar, no window, nothing of a running Tabs is touched.
# Usage: run.sh     exit 0 all passed, 1 a check failed, 2 the harness itself did not work
HERE="$(cd "$(dirname "$0")" && pwd)"; ROOT="$HERE/../.."
SRC="$(cygpath -w "$(realpath "$ROOT/tabs-ui/src/main/java/fxterm/tabs")")"
OUT="$(mktemp -d)"; WOUT="$(cygpath -w "$OUT")"
trap 'rm -rf "$OUT"' EXIT
javac -d "$WOUT" "$SRC\\FolderGroups.java" "$(cygpath -w "$HERE/FolderGroupsTest.java")" || { echo "HARNESS: compile failed"; exit 2; }
java -cp "$WOUT" fxterm.tabs.FolderGroupsTest || exit 1
javac -d "$WOUT" "$SRC\\FolderGroups.java" "$SRC\\TwoLevels.java" "$SRC\\FolderTree.java" "$(cygpath -w "$HERE/TwoLevelsTest.java")" || { echo "HARNESS: compile failed"; exit 2; }
java -cp "$WOUT" fxterm.tabs.TwoLevelsTest || exit 1
javac -d "$WOUT" -cp "$WOUT" "$(cygpath -w "$HERE/FolderTreeTest.java")" || { echo "HARNESS: compile failed"; exit 2; }
java -cp "$WOUT" fxterm.tabs.FolderTreeTest
