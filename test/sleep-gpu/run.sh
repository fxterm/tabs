#!/usr/bin/env bash
# PRP 000V: a tab put to sleep must let go of its terminal screen (canvas and GPU texture). Starts an offscreen Tabs with
# 6 plain cmd tabs on its own user.home (1 at start, 5 by ctl new so each has a running shell), shows each one, hibernates 5, then counts the live canvases and terminal panels
# with jcmd's class histogram (which runs a full GC first). Only the one live tab may still hold a screen.
# Usage: run.sh [jar]     exit 0 passed, 1 a check failed, 2 Tabs did not start
HERE="$(cd "$(dirname "$0")" && pwd)"; ROOT="$HERE/../.."
JAR="$(cygpath -w "$(realpath "${1:-$ROOT/shade/fxterm-tabs.jar}")")"
OUT="$(mktemp -d)"; H="$OUT/home"; mkdir -p "$H/fxterm/tabs"; WH="$(cygpath -w "$H")"; ST="$WH\\state.json"
java -Duser.home="$WH" -Xmx512m -cp "$JAR" fxterm.tabs.Main --offscreen true --state "$ST" --restore false --theme builtin --serve true --quit-after 180000 --tabs 1 --shell cmd.exe >"$OUT/tabs.err" 2>&1 &
jq() { command jq "$@" | tr -d '\r'; }  # jq.exe ends lines with CRLF, and an id with a CR in it is "no tab"
c() { java -cp "$JAR" fxterm.tabs.Main ctl "--state=$ST" "$@" 2>&1; }
for i in $(seq 1 40); do N=$(c list | jq '.windows[0].tabs | length' 2>/dev/null); [ "$N" = "1" ] && break; sleep 1; done
for i in 1 2 3 4 5; do c new "dir=$WH" >/dev/null; done
sleep 3; N=$(c list | jq '[.windows[0].tabs[] | select(.live == true)] | length')
WPID=$(jcmd -l | grep -F "$ST" | awk '{print $1}')
trap '[ -n "$WPID" ] && taskkill //F //PID $WPID >/dev/null 2>&1; sleep 1; rm -rf "$OUT"' EXIT
[ "$N" != "6" ] || [ -z "$WPID" ] && { echo "HARNESS: Tabs did not start (tabs=$N pid=$WPID)"; exit 2; }
IDS=$(c list | jq -r '.windows[0].tabs[].id')
for id in $IDS; do c select id=$id >/dev/null; sleep 1; done
FIRST=$(echo "$IDS" | head -1)
c select id=$FIRST >/dev/null; sleep 1
count() { jcmd $WPID GC.class_histogram | awk -v cls="$1" '$4 == cls {print $2}'; }
B=$(count javafx.scene.canvas.Canvas)
for id in $(echo "$IDS" | tail -n +2); do c hibernate id=$id >/dev/null; done
for i in $(seq 1 60); do L=$(c list | jq '[.windows[0].tabs[] | select(.live == true)] | length'); [ "$L" = "1" ] && break; sleep 1; done
sleep 2
FAIL=0
check() { if [ "$2" = "$3" ]; then echo "ok   $1"; else echo "FAIL $1: expected [$3] got [$2]"; FAIL=1; fi; }
check "6 live tabs hold 6 canvases before" "$B" "6"
check "5 of 6 tabs asleep" "$L" "1"
check "live canvases (one per live tab)" "$(count javafx.scene.canvas.Canvas)" "1"
check "live terminal panels" "$(count com.techsenger.jeditermfx.ui.TerminalPanel)" "1"
# the render side's copy of each canvas holds the texture; it outlived the Canvas in the first fix (only the shown tab
# was ever synced), so it is counted on its own
check "render-side canvases (NGCanvas, hold the textures)" "$(count com.sun.javafx.sg.prism.NGCanvas)" "1"
[ $FAIL = 1 ] && { echo "--- Tabs stderr (last 15 lines)"; tail -15 "$OUT/tabs.err"; }
exit $FAIL
