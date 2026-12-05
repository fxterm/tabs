#!/usr/bin/env bash
# PRP 000W: a tab whose own process is claude (opened with claude as its command, no shell around it) is listed as
# claude and saved with its session, as one under a shell always was; and the saved options carry no first prompt.
# A copy of cmd.exe named claude.exe stands in for claude, with a session file as claude writes it
# (~/.claude/sessions/<pid>.json). Offscreen, on its own user.home; --quit-after makes it save the way a close does.
# Usage: run.sh [jar]     exit 0 passed, 1 a check failed, 2 the harness did not work
HERE="$(cd "$(dirname "$0")" && pwd)"; ROOT="$HERE/../.."
JAR="$(cygpath -w "$(realpath "${1:-$ROOT/shade/fxterm-tabs.jar}")")"
OUT="$(mktemp -d)"; H="$OUT/home"; mkdir -p "$H/fxterm/tabs" "$H/.claude/sessions" "$OUT/bin"
WH="$(cygpath -w "$H")"; ST="$WH\\state.json"; FAKE="$(cygpath -w "$OUT/bin/claude.exe")"
cp /c/Windows/System32/cmd.exe "$OUT/bin/claude.exe"
jq() { command jq "$@" | tr -d '\r'; }  # jq.exe ends lines with CRLF
c() { java -cp "$JAR" fxterm.tabs.Main ctl "--state=$ST" "$@" 2>&1; }
java -Duser.home="$WH" -Xmx512m -cp "$JAR" fxterm.tabs.Main --offscreen true --state "$ST" --restore false --theme builtin --serve true --quit-after 50000 --tabs 1 --shell cmd.exe >"$OUT/tabs.err" 2>&1 &
trap 'taskkill //F //PID $WPID >/dev/null 2>&1; sleep 1; rm -rf "$OUT"' EXIT
for i in $(seq 1 40); do N=$(c list | jq '.windows[0].tabs | length' 2>/dev/null); [ "$N" = "1" ] && break; sleep 1; done
WPID=$(jcmd -l | grep -F "$ST" | awk '{print $1}')
[ "$N" != "1" ] || [ -z "$WPID" ] && { echo "HARNESS: Tabs did not start"; exit 2; }
S1=aaaaaaaa-0000-4000-8000-000000000001; S2=aaaaaaaa-0000-4000-8000-000000000002
DIRECT=$(c new "dir=$WH" "command=$FAKE /k echo FAKE-DIRECT --model sonnet --name direct-tab @notes/first.md" | jq -r .id)
CHILD=$(c new "dir=$WH" "command=cmd.exe /k $FAKE /k echo FAKE-CHILD --model opus @notes/second.md" | jq -r .id)
sleep 3
PD=$(c list | jq -r ".windows[0].tabs[] | select(.id==\"$DIRECT\") | .pid")
PC=$(c list | jq -r ".windows[0].tabs[] | select(.id==\"$CHILD\") | .pid")
PCC=$(powershell -NoProfile -Command "(Get-CimInstance Win32_Process -Filter \"ParentProcessId=$PC and Name='claude.exe'\").ProcessId" | tr -d '\r')
[ -z "$PD" ] || [ -z "$PCC" ] && { echo "HARNESS: fake claude not running (direct=$PD child=$PCC)"; exit 2; }
session() { printf '{"pid":%s,"sessionId":"%s","cwd":"%s","status":"idle","name":"%s"}' "$1" "$2" "$(echo "$WH" | sed 's/\\/\\\\/g')" "$3" > "$H/.claude/sessions/$1.json"; }
session $PD $S1 direct-tab; session $PCC $S2 child-tab
FAIL=0
check() { if [ "$2" = "$3" ]; then echo "ok   $1"; else echo "FAIL $1: expected [$3] got [$2]"; FAIL=1; fi; }
L=$(c list)
check "list: claude in a shell" "$(echo "$L" | jq -r ".windows[0].tabs[] | select(.id==\"$CHILD\") | .claude.session")" "$S2"
check "list: claude as the tab's own process" "$(echo "$L" | jq -r ".windows[0].tabs[] | select(.id==\"$DIRECT\") | .claude.session")" "$S1"
for i in $(seq 1 70); do jcmd -l | grep -qF "$ST" || break; sleep 1; done
saved() { jq -r ".[] | select(.claudeSessionId==\"$1\") | .claudeArgs | join(\" \")" "$OUT/home/state.json" 2>/dev/null; }
check "saved on close: claude in a shell, options without the prompt" "$(saved $S2)" "--model opus"
check "saved on close: claude as the tab's own process, options without the prompt" "$(saved $S1)" "--model sonnet --name direct-tab"
[ $FAIL = 1 ] && { echo "--- Tabs stderr (last 10 lines)"; tail -10 "$OUT/tabs.err"; }
exit $FAIL
