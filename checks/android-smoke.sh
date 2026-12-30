#!/usr/bin/env bash
set -euo pipefail
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -r -e class com.sahm.download.InstagramMetadataTest com.sahm.download.test/androidx.test.runner.AndroidJUnitRunner | tee android-smoke.txt
grep -q 'OK (12 tests)' android-smoke.txt
adb shell am instrument -w -r -e class com.sahm.download.SahmEightTest com.sahm.download.test/androidx.test.runner.AndroidJUnitRunner | tee -a android-smoke.txt
grep -q 'OK (3 tests)' android-smoke.txt
adb shell am instrument -w -r -e class com.sahm.download.LiveInstagramSmoke com.sahm.download.test/androidx.test.runner.AndroidJUnitRunner | tee -a android-smoke.txt
grep -q 'OK (1 test)' android-smoke.txt
