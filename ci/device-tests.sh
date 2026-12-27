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
adb shell wm size 900x1800
adb shell wm density 400
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb install -t artifacts/TouchCat-debug.apk
adb install -t artifacts/device-tests.apk
adb shell appops set "$package" SYSTEM_ALERT_WINDOW allow
if [ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" -ge 33 ]; then
    adb shell pm grant "$package" android.permission.POST_NOTIFICATIONS
fi
adb logcat -c
adb shell am instrument -w -r "$package.test/androidx.test.runner.AndroidJUnitRunner" | tee reports/tests.txt
grep -Eq 'OK \([1-9][0-9]* tests?\)' reports/tests.txt
