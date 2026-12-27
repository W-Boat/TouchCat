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
run_tests permissions -e class "$package.AccessTest#optionalAccessOnStockDevice" || status=1
if [ "$api" = 35 ]; then
    # Use a clean, disposable AVD. Pin the official manager by release and digest.
    manager=moe.shizuku.privileged.api
    curl -fsSL --retry 3 --max-time 90 -o artifacts/shizuku.apk \
        'https://github.com/RikkaApps/Shizuku/releases/download/v13.6.0/shizuku-v13.6.0.r1086.2650830c-release.apk'
    echo '6e273ab0e991c4e79bc8b1bbb9b9dd739ccac1a8712a541a214078886b7b790f  artifacts/shizuku.apk' | sha256sum --check
    adb install artifacts/shizuku.apk
    apk=$(adb shell pm path "$manager" | tr -d '\r' | sed -n 's/^package://p')
    test -n "$apk"
    adb shell "${apk%/*}/lib/x86_64/libshizuku.so"
    adb shell pm revoke "$package" android.permission.POST_NOTIFICATIONS
    run_tests shizuku -e touchcatTestAvd true -e class "$package.AccessTest#shizukuGrantsOnlyTheChosenPermission" || status=1
    adb logcat -d -t 1600 > reports/shizuku-logcat.txt
fi
adb shell appops set "$package" SYSTEM_ALERT_WINDOW allow
if [ "$api" -ge 33 ]; then
    adb shell pm grant "$package" android.permission.POST_NOTIFICATIONS
fi
run_tests interactive -e class "$package.TouchCatTest" || status=1
exit "$status"
