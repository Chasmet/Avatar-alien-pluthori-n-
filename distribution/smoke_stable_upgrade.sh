#!/usr/bin/env bash
# Uniquement dans l’émulateur neuf du workflow de publication.
set -euo pipefail
test "${GITHUB_ACTIONS:-}" = true
test "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1 || test "$(adb shell getprop ro.boot.qemu | tr -d '\r')" = 1
package=fr.chk.alienlive
name=$(python3 -c 'import json;print(json.load(open("update.json"))["versionName"])')
apk="distribution/CHK-Alien-Live-v$name.apk"
adb install -g "$RUNNER_TEMP/reference/CHK-Alien-Live-v0.6.9.apk"
adb shell am start -W -n "$package/.MainActivity"
sleep 3
uid_before=$(adb shell pm list packages -U "$package" | tr -d '\r')
test -n "$uid_before"
adb install -r -g "$RUNNER_TEMP/reference/CHK-Alien-Live-v0.6.44.apk"
test "$uid_before" = "$(adb shell pm list packages -U "$package" | tr -d '\r')"
adb shell dumpsys package "$package" | grep -F "versionName=0.6.44"
adb shell am start -W -n "$package/.MainActivity"
sleep 4
adb shell pidof "$package"
adb install -r -g "$RUNNER_TEMP/reference/CHK-Alien-Live-v0.6.45.apk"
test "$uid_before" = "$(adb shell pm list packages -U "$package" | tr -d '\r')"
adb shell dumpsys package "$package" | grep -F "versionName=0.6.45"
adb shell am start -W -n "$package/.MainActivity"
sleep 4
adb shell pidof "$package"
adb install -r -g "$apk"
test "$uid_before" = "$(adb shell pm list packages -U "$package" | tr -d '\r')"
adb shell dumpsys package "$package" | grep -F "versionName=$name"
adb shell am force-stop "$package"
adb logcat -c
adb shell am start -W -n "$package/.MainActivity"
sleep 7
adb shell pidof "$package"
adb shell dumpsys activity activities | grep -E "mResumedActivity.*fr[.]chk[.]alienlive/.*MainActivity"
adb exec-out screencap -p > "$RUNNER_TEMP/pluthor-screen.png"
test -s "$RUNNER_TEMP/pluthor-screen.png"
echo "Mise à jour stable 0.6.9 puis 0.6.44 puis 0.6.45 vers $name, UID conservé et activité principale au premier plan."
