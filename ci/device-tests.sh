#!/usr/bin/env bash
set -euo pipefail
package=io.github.wboat.touchcat
# Never automate permission dialogs or change adbd on a connected personal device.
test "${GITHUB_ACTIONS:-}" = true
adb shell getprop ro.hardware | grep -Eq '^(ranchu|goldfish)'
mkdir -p reports
collect() {
    timeout 12 adb exec-out screencap -p > reports/last-screen.png || true
    timeout 12 adb logcat -d -t 1200 > reports/logcat.txt || true
    timeout 30 adb pull "/sdcard/Android/data/$package/files/test-output/." reports/ || true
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
    local name=$1 limit=100
    shift
    if [ "$name" = interactive ]; then limit=540; fi
    echo "Running device test $name"
    if ! timeout "$limit" adb shell am instrument -w -r "$@" "$package.test/androidx.test.runner.AndroidJUnitRunner" | tee "reports/$name.txt" ||
        ! grep -Eq 'OK \([1-9][0-9]* tests?\)' "reports/$name.txt"; then
        timeout 10 adb exec-out screencap -p > "reports/$name-failed.png" || true
        timeout 10 adb logcat -d -t 1600 > "reports/$name-logcat.txt" || true
        timeout 10 adb shell am force-stop "$package" || true
        return 1
    fi
}
status=0
adb shell appops set "$package" SYSTEM_ALERT_WINDOW ignore
run_tests preview -e class "$package.PreviewOnlyTest" || status=1
adb shell am force-stop "$package"
run_tests restart -e class "$package.ColdStartTest" || status=1
run_tests sounds -e class "$package.sound.CatSoundsTest" || status=1
run_tests permissions -e touchcatTestAvd true -e class "$package.AccessTest#optionalAccessOnStockDevice" || status=1
if [ "$api" = 35 ]; then
    # Use a clean, disposable AVD. Pin the official manager by release and digest.
    manager=moe.shizuku.privileged.api
    curl -fsSL --retry 3 --max-time 90 -o artifacts/shizuku.apk \
        'https://github.com/RikkaApps/Shizuku/releases/download/v13.6.0/shizuku-v13.6.0.r1086.2650830c-release.apk'
    echo '6e273ab0e991c4e79bc8b1bbb9b9dd739ccac1a8712a541a214078886b7b790f  artifacts/shizuku.apk' | sha256sum --check
    adb install artifacts/shizuku.apk
    apk=$(adb shell pm path "$manager" | tr -d '\r' | sed -n 's/^package://p')
    test -n "$apk"
    adb shell pm revoke "$package" android.permission.POST_NOTIFICATIONS
    timeout 20 adb shell "${apk%/*}/lib/x86_64/libshizuku.so"
    # Let the manager connect before instrumentation restarts the client's process.
    timeout 30 adb logcat -b main -m 1 -e 'attachApplication' ShizukuApplication:I '*:S'
    run_tests shizuku -e touchcatTestAvd true -e class "$package.AccessTest#shizukuGrantsOnlyTheChosenPermission" || status=1
    adb logcat -d -t 1600 > reports/shizuku-logcat.txt
fi
if [ "$api" = 37 ]; then
    # Only a disposable AOSP userdebug emulator provides this test identity. Verify the
    # payload both before and after changing UID. The app still runs as a regular app.
    (
        test "$(adb shell getprop ro.build.type | tr -d '\r')" = userdebug
        main_apk=$(adb shell pm path "$package" | tr -d '\r' | sed -n 's/^package://p')
        test_apk=$(adb shell pm path "$package.test" | tr -d '\r' | sed -n 's/^package://p')
        probe() {
            test "$(adb shell id -u | tr -d '\r')" = "$1"
            adb shell "CLASSPATH='$main_apk:$test_apk' /system/bin/app_process /system/bin $package.RootCommandProbe" | tee "reports/root-$1.txt"
            grep -F "uid=$1 operation=NOTIFICATIONS exit=$2" "reports/root-$1.txt"
        }
        probe 2000 77
        # adbd changes transport as it drops privileges. wait-for-device can
        # return while the old root transport is still briefly visible.
        restore_shell() {
            adb unroot || true
            for attempt in {1..16}; do
                if timeout 8 adb wait-for-device && [ "$(adb shell id -u 2>/dev/null | tr -d '\r')" = 2000 ]; then
                    return 0
                fi
                sleep 1
            done
            return 1
        }
        trap restore_shell EXIT
        adb root
        adb wait-for-device
        probe 0 0
        restore_shell
        trap - EXIT
    )
    adb shell appops get "$package" SYSTEM_ALERT_WINDOW | grep -i allow
    adb shell dumpsys package "$package" | grep -F 'android.permission.POST_NOTIFICATIONS: granted=true'
else
    adb shell appops set "$package" SYSTEM_ALERT_WINDOW allow
    if [ "$api" -ge 33 ]; then
        adb shell pm grant "$package" android.permission.POST_NOTIFICATIONS
    fi
fi
run_tests interactive -e class "$package.TouchCatTest" || status=1
if [ "$api" -ge 33 ]; then
    adb shell pm revoke "$package" android.permission.POST_NOTIFICATIONS
    run_tests unlock -e touchcatTestAvd true -e class "$package.AccessTest#crossAppUnlockWithNotificationsOff" || status=1
    adb shell pm grant "$package" android.permission.POST_NOTIFICATIONS
fi
run_tests wallpaper -e class "$package.WallpaperRenderTest" || status=1
exit "$status"
