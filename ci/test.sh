#!/usr/bin/env bash
set -euo pipefail
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell pm grant eu.expresselectro.talkingclock android.permission.POST_NOTIFICATIONS
adb shell am instrument -w -r eu.expresselectro.talkingclock.test/androidx.test.runner.AndroidJUnitRunner | tee /tmp/clock-test
grep -Eq 'OK \(1 test\)' /tmp/clock-test
