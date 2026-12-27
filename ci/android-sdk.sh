#!/usr/bin/env bash
set -euo pipefail
"$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" \
    'platforms;android-37.2' 'build-tools;36.0.0' 'ndk;28.2.13676358' 'cmake;3.22.1'
