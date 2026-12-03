#!/usr/bin/env bash
set -euo pipefail
umask 077
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
export CLOCK_CI_PASSWORD
CLOCK_CI_PASSWORD=$(openssl rand -hex 32)
keytool -genkeypair -storetype PKCS12 -keystore "$work/test.p12" -storepass:env CLOCK_CI_PASSWORD \
  -alias ci -keyalg RSA -keysize 2048 -validity 2 -dname "CN=CI emulator test"
signer="$ANDROID_HOME/build-tools/35.0.0/apksigner"
sign_and_install() {
  "$signer" sign --ks "$work/test.p12" --ks-pass env:CLOCK_CI_PASSWORD --out "$work/$2.apk" "$1"
  adb install -r -t "$work/$2.apk"
}
package=eu.expresselectro.talkingclock
runner="$package.test/androidx.test.runner.AndroidJUnitRunner"
run_test() {
  local selector=$1
  adb shell am instrument -w -r -e phase "${selector##*#}" -e class "$package.$selector" "$runner" | tr -d '\r' | tee "$work/results.txt"
  grep -Eq '^OK \([1-9][0-9]* tests?\)$' "$work/results.txt"
  ! grep -Eq 'INSTRUMENTATION_(FAILED|ABORTED)|FAILURES!!!|INSTRUMENTATION_STATUS_CODE: (-[1-9]|-?[0-9][0-9])' "$work/results.txt" || return 1
}
sign_and_install upgrade-baseline/app/build/outputs/apk/release/app-release-unsigned.apk baseline
sign_and_install app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk tests
run_test 'InstallTest#saveSettingsOnOldVersion'
sign_and_install app/build/outputs/apk/release/app-release-unsigned.apk clock
run_test 'InstallTest#settingsSurviveUpgrade'
run_test 'InstallTest#launcherAndServiceStartOnSupportedAndroid'
api=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
if (( api >= 33 )); then
  perm=android.permission.POST_NOTIFICATIONS
  adb shell pm revoke "$package" "$perm"
  adb shell pm set-permission-flags "$package" "$perm" user-set user-fixed
  run_test 'InstallTest#startAfterNotificationPermissionDenied'
  adb shell pm clear-permission-flags "$package" "$perm" user-set user-fixed
  adb shell pm grant "$package" "$perm"
fi
if (( api >= 29 )); then
  run_test ClockTest
fi
