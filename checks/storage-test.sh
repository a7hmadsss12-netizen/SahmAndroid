#!/usr/bin/env bash
set -euo pipefail
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -r -e class com.sahm.download.StorageDestinationTest com.sahm.download.test/androidx.test.runner.AndroidJUnitRunner | tee storage-test.txt
grep -q 'OK (1 test)' storage-test.txt
