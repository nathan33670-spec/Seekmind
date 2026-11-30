#!/usr/bin/env bash
# E2E-18 (docs/06-qualite-tests-ci.md §4.2, ticket M10-06): the process of SeekMind is killed as the system
# kills it when memory runs short, the system starts the accessibility service again, and the service
# captures. Played from adb, because an instrumentation stops the package at its start and at its end.
#   scripts/e2e/process-death.sh <app APK> <test APK>
# Steps that need the application's graph are ProcessDeathE2ETest#prepare and #verify. No fixed wait:
# every step polls for its condition (the log line of a capture, a new process) until a deadline.
set -euo pipefail

app_apk="${1:?usage: process-death.sh <app APK> <test APK>}"
test_apk="${2:?usage: process-death.sh <app APK> <test APK>}"

APP=fr.corsicajack.seekmind.debug
TESTS="$APP.test/androidx.test.runner.AndroidJUnitRunner"
CLASS=fr.corsicajack.seekmind.ProcessDeathE2ETest
SERVICE="$APP/fr.corsicajack.seekmind.engine.capture.SeekMindAccessibilityService"
FIXTURE=fr.corsicajack.seekmind.fixture
DEADLINE_S=60
ATTEMPT_S=20

log() { echo "process-death: $*"; }
fail() { log "FAILED: $*" >&2; exit 1; }

# One step of ProcessDeathE2ETest; extra arguments go to `am instrument`.
instrument() {
  local step="$1"; shift
  local out
  out="$(adb shell am instrument -w "$@" -e class "$CLASS#$step" "$TESTS" | tr -d '\r')"
  echo "$out"
  grep -q '^OK (1 test)' <<<"$out" || fail "step $step"
}

# The device clock, in the format of `logcat -T`. `adb shell` hands its arguments to the device's shell as
# one line: whatever holds a space or a shell character is quoted for that shell.
device_time() { adb shell "date '+%m-%d %H:%M:%S.000'" | tr -d '\r'; }

app_pid() { adb shell pidof "$APP" | tr -d '\r' || true; }

# Opens a fixture screen until the pipeline logs that it stored or deduplicated a capture. A screen opened
# before the router has read the settings is missed and sends no other event: it is opened again.
capture() {
  local activity="$1" attempt since
  for attempt in 1 2 3; do
    since="$(device_time)"
    adb shell am start -W -S -n "$FIXTURE/$FIXTURE.$activity" > /dev/null
    if timeout "$ATTEMPT_S" adb shell "logcat -T '$since' -m 1 -e '^capture_(stored|deduplicated)'" > /dev/null; then
      log "$activity captured (attempt $attempt)"
      return 0
    fi
  done
  fail "$activity not captured"
}

# The suites that follow start from a fresh installation, as the Gradle runs leave it.
cleanup() {
  adb unroot > /dev/null 2>&1 && adb wait-for-device || true
  adb uninstall "$APP.test" > /dev/null 2>&1 || true
  adb uninstall "$APP" > /dev/null 2>&1 || true
  adb shell settings delete secure enabled_accessibility_services > /dev/null 2>&1 || true
  adb shell settings delete secure accessibility_enabled > /dev/null 2>&1 || true
  adb shell am force-stop "$FIXTURE" > /dev/null 2>&1 || true
}
trap cleanup EXIT

adb install -r -t "$app_apk" > /dev/null
adb install -r -t "$test_apk" > /dev/null

instrument prepare

# The end of the instrumentation stopped the package; turning the service on starts a process of its own.
adb shell settings put secure enabled_accessibility_services "$SERVICE"
adb shell settings put secure accessibility_enabled 1
capture PlainTextActivity

# The launcher on screen, which SeekMind ignores: once started again, the service has nothing to capture
# before EditableActivity, so the log line it waits for can only be that screen's.
adb shell input keyevent KEYCODE_HOME
old="$(app_pid)"
[ -n "$old" ] || fail "no SeekMind process"
# The device clock has whole seconds only: the screen of before was seen before the end of this second,
# the one of after from its start.
killed_s=$(adb shell date +%s | tr -d '\r')
before_end=$(( (killed_s + 1) * 1000 ))
after_start=$(( killed_s * 1000 ))
# SIGKILL, as the low memory killer does; root on the emulator image.
adb root > /dev/null && adb wait-for-device
adb shell kill -9 "$old"
log "process $old killed"

deadline=$(( SECONDS + DEADLINE_S ))
while :; do
  pid="$(app_pid)"
  [ -n "$pid" ] && [ "$pid" != "$old" ] && break
  [ "$SECONDS" -lt "$deadline" ] || fail "the system did not start SeekMind again"
  sleep 1
done
log "started again as process $pid"
capture EditableActivity

instrument verify -e before "$before_end" -e since "$after_start"
log "OK"
