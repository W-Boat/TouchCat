#!/usr/bin/env bash
set -euo pipefail
package=io.github.wboat.touchcat
mkdir -p reports
collect() {
    adb exec-out screencap -p > reports/last-screen.png || true
    adb logcat -d -t 1200 > reports/logcat.txt || true
    adb pull "/sdcard/Android/data/$package/files/test-output/." reports/ || true
}
trap collect EXIT
# Use the AVD's native resolution. Resizing during boot can restart the launcher.
{
    adb shell getprop ro.build.fingerprint
    adb shell wm size
    adb shell wm density
    adb shell getconf PAGE_SIZE || true
} | tee reports/device.txt
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb shell input keyevent KEYCODE_HOME
adb install -t artifacts/TouchCat-debug.apk
adb install -t artifacts/device-tests.apk
api=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
if [ "$api" = 35 ]; then
    adb shell cmd locale set-app-locales "$package" --locales zh-CN
    adb shell cmd locale get-app-locales "$package" | tee -a reports/device.txt
fi
adb logcat -c
run_tests() {
    local name=$1
    shift
    adb shell am instrument -w -r "$@" "$package.test/androidx.test.runner.AndroidJUnitRunner" | tee "reports/$name.txt"
    grep -Eq 'OK \([1-9][0-9]* tests?\)' "reports/$name.txt"
}
status=0
adb shell appops set "$package" SYSTEM_ALERT_WINDOW ignore
run_tests preview -e class "$package.PreviewOnlyTest" || status=1
adb shell am force-stop "$package"
run_tests restart -e class "$package.ColdStartTest" || status=1
adb shell appops set "$package" SYSTEM_ALERT_WINDOW allow
if [ "$api" -ge 33 ]; then
    adb shell pm grant "$package" android.permission.POST_NOTIFICATIONS
fi
run_tests interactive -e class "$package.TouchCatTest" || status=1
exit "$status"
