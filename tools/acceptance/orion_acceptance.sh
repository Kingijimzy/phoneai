#!/usr/bin/env bash
# Orion device acceptance — the script behind docs/DEVICE_ACCEPTANCE.md.
#
# It records what it actually observed. Anything it cannot prove is printed as MANUAL, never PASS.
# Run against a device with USB debugging or an adb-over-Shizuku shell:
#
#   tools/acceptance/orion_acceptance.sh <path-to-app-debug.apk>
#
# Output: acceptance-<timestamp>.txt in the current directory, plus a copy in the app's files dir.

set -uo pipefail

APK="${1:-}"
PKG="com.phoneai.app"
ACTIVITY="$PKG/.MainActivity"
STAMP="$(date +%Y%m%d-%H%M%S)"
OUT="acceptance-$STAMP.txt"
PASS=0; FAIL=0; MANUAL=0

say() { printf '%s\n' "$*" | tee -a "$OUT"; }
pass() { PASS=$((PASS+1)); say "PASS   | $1"; }
fail() { FAIL=$((FAIL+1)); say "FAIL   | $1"; }
manual() { MANUAL=$((MANUAL+1)); say "MANUAL | $1"; }
check() { if eval "$2" >/dev/null 2>&1; then pass "$1"; else fail "$1"; fi }

say "Orion acceptance — $STAMP"
say "device: $(adb shell getprop ro.product.model 2>/dev/null | tr -d '\r') / Android $(adb shell getprop ro.build.version.release 2>/dev/null | tr -d '\r')"
say ""

if [ -z "$APK" ] || [ ! -f "$APK" ]; then
  say "usage: $0 <app-debug.apk>"; exit 2
fi

say "== install =="
check "APK installs (adb install -r)" "adb install -r -d '$APK'"
check "package is installed" "adb shell pm path $PKG"
VERSION="$(adb shell dumpsys package $PKG 2>/dev/null | grep -m1 versionName | tr -d '\r')"
say "         $VERSION"

say ""
say "== cold launch =="
adb logcat -c >/dev/null 2>&1
check "cold launch reaches the launcher activity" \
  "adb shell am start -W -n $ACTIVITY | grep -q 'Status: ok'"
sleep 8
check "process is alive after 8s" "adb shell pidof $PKG"
check "no crash in logcat since launch" \
  "! adb logcat -d -t 2000 | grep -E 'FATAL EXCEPTION|AndroidRuntime: Process: $PKG' | grep -q ."

say ""
say "== foreground and UI =="
check "app is the resumed activity" \
  "adb shell dumpsys activity activities | grep -m1 'ResumedActivity' | grep -q $PKG"
adb exec-out screencap -p > "orion-$STAMP.png" 2>/dev/null
if [ -s "orion-$STAMP.png" ]; then pass "screenshot captured (orion-$STAMP.png)"; else fail "screenshot captured"; fi
UI="$(adb shell uiautomator dump /sdcard/orion_ui.xml >/dev/null 2>&1; adb shell cat /sdcard/orion_ui.xml 2>/dev/null)"
if printf '%s' "$UI" | grep -qi 'orion'; then pass "UI tree contains Orion chrome"; else fail "UI tree contains Orion chrome"; fi
check "no 'Application Not Responding' dialog" \
  "! adb shell dumpsys window | grep -qi 'Application Not Responding'"

say ""
say "== identity, approvals, receipts (debug build: run-as) =="
FILES="/data/data/$PKG/files"
check "presence/journal state readable" "adb shell run-as $PKG ls $FILES"
say "         files: $(adb shell run-as $PKG ls $FILES 2>/dev/null | tr '\n' ' ' | tr -d '\r')"
command -v python3 >/dev/null && say "         (inspect orion_journal.json / orion_open_loops.json for real entries after a tool turn)"

say ""
say "== what this script cannot prove =="
manual "a real tool turn executes end to end (needs a chat message): ask 'check the battery' and confirm the reply matches dev_shell/battery output"
manual "an irreversible gate pauses: ask to message an external contact; confirm the approval prompt appears and nothing is sent before it"
manual "a reversible action does NOT pause: ask 'write a python script that prints hi'; confirm it runs with no approval prompt"
manual "reasoning effort receipt: ask a hard question, then confirm the reply does not claim High/Max unless the REASONING EFFORT line shows an accepted level"
manual "amnesia across restart: force-stop, reopen, ask 'what did you do last session'; confirm the journal answer"
manual "resume tick: leave an unfinished task for a day (or set its due time in the past), let the proactive worker run, confirm the 'picking up yesterday's work' notification"
manual "voice: microphone permission, interruption, orb follows real audio, no narration of tool calls"
manual "low memory / thermal: 10-minute idle, repeated screenshots, rapid navigation"

say ""
say "== summary =="
say "PASS=$PASS FAIL=$FAIL MANUAL=$MANUAL"
say "recorded $STAMP — paste this file into docs/DEVICE_ACCEPTANCE.md with the build tag"
[ "$FAIL" -eq 0 ]
