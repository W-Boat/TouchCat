#!/usr/bin/env bash
# Single-use application for the hosted emulator only. No distribution credentials.
set -euo pipefail
cd ci/follow-fixture
tools="$ANDROID_HOME/build-tools/36.0.0"
android="$ANDROID_HOME/platforms/android-35/android.jar"
out="$RUNNER_TEMP/reader"
mkdir -p "$out/classes"
javac --release 8 -classpath "$android" -d "$out/classes" Reader.java
"$tools/d8" --min-api 28 --lib "$android" --output "$out" "$out"/classes/io/github/wboat/followfixture/*.class
"$tools/aapt2" link -I "$android" --manifest AndroidManifest.xml -o "$out/base.apk"
cd "$out"
zip -q base.apk classes.dex
"$tools/zipalign" -f 4 base.apk fixture.apk
keytool -genkeypair -keystore emulator.p12 -storepass android -alias emulator -dname CN=Fixture -keyalg RSA -validity 2
"$tools/apksigner" sign --ks emulator.p12 --ks-pass pass:android fixture.apk
