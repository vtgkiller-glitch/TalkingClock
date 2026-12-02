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
sign_and_install app/build/outputs/apk/release/app-release-unsigned.apk clock
sign_and_install app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk tests
adb shell pm grant eu.expresselectro.talkingclock android.permission.POST_NOTIFICATIONS
adb shell am instrument -w -r eu.expresselectro.talkingclock.test/androidx.test.runner.AndroidJUnitRunner | tee "$work/results.txt"
grep -Eq 'OK \(1 test\)' "$work/results.txt"
