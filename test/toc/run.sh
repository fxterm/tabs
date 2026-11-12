#!/usr/bin/env bash
# PRP 27: TOC profiles. Starts an offscreen Tabs with a plain cmd tab, on its own user.home (so a running Tabs and the user's own profiles are never touched), and checks:
#  - with no profile file, the built-in claude-code profile is used and finds nothing in a plain shell;
#  - a saved profile with its own regexes finds its points, `profile=` forces one, a bad regex does not break the others;
#  - an automatic profile whose Program pattern matches the tab (cmd.exe) is picked by itself, and is not when `auto` is false.
# Usage: run.sh [jar]     exit 0 all passed, 1 a check failed, 2 Tabs did not start
HERE="$(cd "$(dirname "$0")" && pwd)"; ROOT="$HERE/../.."
JAR="$(cygpath -w "$(realpath "${1:-$ROOT/shade/fxterm-tabs.jar}")")"
OUT="$(mktemp -d)"; H="$OUT/home"; mkdir -p "$H/fxterm/tabs"; WH="$(cygpath -w "$H")"; ST="$WH\\state.json"
trap 'taskkill //F //PID $PID >/dev/null 2>&1; rm -rf "$OUT"' EXIT
java -Duser.home="$WH" -Xmx512m -cp "$JAR" fxterm.tabs.Main --offscreen true --state "$ST" --restore false --theme builtin --serve true --quit-after 90000 --shell cmd.exe >/dev/null 2>&1 &
PID=$!
c() { java -cp "$JAR" fxterm.tabs.Main ctl "--state=$ST" "$@" 2>&1; }
for i in $(seq 1 40); do ID=$(c list | jq -r '.windows[0].tabs[0].id // empty' 2>/dev/null); [ -n "$ID" ] && break; sleep 1; done
[ -z "$ID" ] && { echo "HARNESS: Tabs did not start"; exit 2; }
sleep 3
for t in "echo TOC: first thing" "echo NOTE a reply" "echo TOC: second thing" "echo NOTE another reply" "echo NOTE (skip me)"; do c send id=$ID enter=true text="$t" >/dev/null; sleep 1; done
sleep 2
FAIL=0
check() { if [ "$2" = "$3" ]; then echo "ok   $1"; else echo "FAIL $1: expected [$3] got [$2]"; FAIL=1; fi; }
toc() { c toc id=$ID "$@"; }

R=$(toc); check "no file: built-in claude-code is the default" "$(echo "$R" | jq -r .profile)" "claude-code"
check "no file: claude-code finds nothing in a plain shell" "$(echo "$R" | jq '.turns | length')" "0"

cat > "$H/fxterm/tabs/toc-profiles.json" <<'EOF'
[
 {"name":"plain","userRegex":"^TOC: (.+)$","aiRegex":"^NOTE (.+)$","aiIgnore":"^\\(skip","firstChars":"TN","command":"cmd\\.exe","auto":true},
 {"name":"broken","userRegex":"^TOC: (.+$","aiRegex":"^NOTE (.+)$","auto":false}
]
EOF
R=$(toc profile=plain)
check "custom profile: user points" "$(echo "$R" | jq -c '[.turns[] | select(.user) | .text]')" '["first thing","second thing"]'
check "custom profile: replies, with the ignored one left out" "$(echo "$R" | jq -c '[.turns[] | select(.user | not) | .text]')" '["a reply","another reply"]'
check "custom profile: in buffer order" "$(echo "$R" | jq -c '[.turns[].text]')" '["first thing","a reply","second thing","another reply"]'
R=$(toc profile=broken)
check "broken regex: the profile still works for what compiles" "$(echo "$R" | jq -c '[.turns[].text]')" '["a reply","another reply","(skip me)"]'
R=$(toc)
check "automatic: Program pattern matches cmd.exe" "$(echo "$R" | jq -r .profile)" "plain"
sed -i 's/"auto":true/"auto":false/' "$H/fxterm/tabs/toc-profiles.json"
R=$(toc)
check "automatic off: back to claude-code" "$(echo "$R" | jq -r .profile)" "claude-code"
exit $FAIL
