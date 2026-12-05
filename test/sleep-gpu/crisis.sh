#!/usr/bin/env bash
# PRP 000V: the window that stopped drawing on 2026-12-05, made on purpose. An offscreen Tabs with a 40 MB graphics pool (each terminal about 4 MB, Tabs itself about 27)
# (prism.maxvram) gets 6 cmd tabs, each shown once, until every frame fails as it did that day (render errors counted
# by `ctl gfx`). Then two ways out, each in its own window:
#   A. hibernate 5 of the 6 (no release): does drawing come back?
#   B. `ctl release`: the limit goes up, drawing must come back, and typing into the tab must show.
# Usage: crisis.sh [jar]     exit 0 passed, 1 a check failed, 2 Tabs did not start
HERE="$(cd "$(dirname "$0")" && pwd)"; ROOT="$HERE/../.."
JAR="$(cygpath -w "$(realpath "${1:-$ROOT/shade/fxterm-tabs.jar}")")"
jq() { command jq "$@" | tr -d '\r'; }  # jq.exe ends lines with CRLF, and an id with a CR in it is "no tab"
FAIL=0
check() { if [ "$2" = "$3" ]; then echo "ok   $1"; else echo "FAIL $1: expected [$3] got [$2]"; FAIL=1; fi; }

crisis() {  # starts a window and drives it into the crisis; sets OUT, ST, WPID, IDS
    OUT="$(mktemp -d)"; local H="$OUT/home"; mkdir -p "$H/fxterm/tabs"; WH="$(cygpath -w "$H")"; ST="$WH\\state.json"
    java -Dprism.maxvram=40m -Duser.home="$WH" -Xmx512m -cp "$JAR" fxterm.tabs.Main --offscreen true --state "$ST" --restore false --theme builtin --serve true --quit-after 150000 --tabs 1 --shell cmd.exe >"$OUT/tabs.err" 2>&1 &
    for i in $(seq 1 40); do N=$(c list | jq '.windows[0].tabs | length' 2>/dev/null); [ "$N" = "1" ] && break; sleep 1; done
    WPID=$(jcmd -l | grep -F "$ST" | awk '{print $1}')
    [ "$N" != "1" ] || [ -z "$WPID" ] && { echo "HARNESS: Tabs did not start"; exit 2; }
    for i in 1 2 3 4 5; do c new "dir=$WH" >/dev/null; sleep 1.5; done
    IDS=$(c list | jq -r '.windows[0].tabs[].id')
    for id in $IDS; do c select id=$id >/dev/null; sleep 0.7; done; sleep 2
}
c() { java -cp "$JAR" fxterm.tabs.Main ctl "--state=$ST" "$@" 2>&1; }
errors() { c gfx | jq -r .renderErrors.count; }
growing() { local a b; sleep 2; a=$(errors); sleep 3; b=$(errors); [ "$b" -gt "$a" ] && echo yes || echo no; }
stop() { taskkill //F //PID $WPID >/dev/null 2>&1; sleep 1; rm -rf "$OUT"; }
hibernate5() {
    LAST=$(echo "$IDS" | tail -1)
    for id in $(echo "$IDS" | head -n -1); do c hibernate id=$id >/dev/null; done
    for i in $(seq 1 30); do L=$(c list | jq '[.windows[0].tabs[] | select(.live == true)] | length'); [ "$L" = "1" ] && break; sleep 1; done
}

echo "--- A: hibernate only"
crisis
check "A: crisis reproduced (render errors growing)" "$(growing)" "yes"
hibernate5
echo "     A: drawing back after hibernating 5 of 6 without release: $([ "$(growing)" = no ] && echo yes || echo no) (reported, not required)"
stop

echo "--- B: release"
crisis
check "B: crisis reproduced (render errors growing)" "$(growing)" "yes"
R=$(c release)
check "B: release raised the limit" "$(echo "$R" | jq -r .limitRaisedMb)" "256.0"
check "B: drawing back after release" "$(growing)" "no"
hibernate5
c select id=$LAST >/dev/null; c send id=$LAST enter=true text="echo AFTER-THE-CRISIS" >/dev/null; sleep 2
check "B: typing shows in the live tab" "$(c tail id=$LAST n=5 | jq -r '.lines[]' | grep -c '^AFTER-THE-CRISIS')" "1"
check "B: render-side canvases after hibernating 5" "$(jcmd $WPID GC.class_histogram | awk '$4 == "com.sun.javafx.sg.prism.NGCanvas" {print $2}')" "1"
check "B: still drawing at the end" "$(growing)" "no"
stop
exit $FAIL
