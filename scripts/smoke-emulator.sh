#!/usr/bin/env bash
# Run on a booted, disposable AVD. The default home selection is left unchanged.
set -euo pipefail
if [[ $# -lt 2 || $# -gt 3 || ! $1 =~ ^emulator-[0-9]+$ ]]; then
    echo 'Usage: scripts/smoke-emulator.sh emulator-5554 updated.apk [previous.apk]' >&2
    exit 2
fi
export ANDROID_SERIAL="$1"
[[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == "1" ]]
[[ "$(adb shell getprop sys.boot_completed | tr -d '\r')" == "1" ]]
package=dev.aetherflow.launcher
if [[ $# -eq 3 ]]; then
    adb install -r "$3"
    adb shell dumpsys package "$package" | grep 'versionName='
fi
adb install -r "$2"
adb shell dumpsys package "$package" | grep -F 'versionName=0.2.0'
adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.HOME -n "$package/.LauncherActivity"
sleep 15
adb shell pidof "$package"
adb shell dumpsys activity activities | grep -E "mResumedActivity.*dev[.]aetherflow[.]launcher"
mkdir -p app/build/screens-device
adb exec-out screencap -p >app/build/screens-device/home.png
test -s app/build/screens-device/home.png
