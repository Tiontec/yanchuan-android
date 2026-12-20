#!/bin/bash
set -euo pipefail
adb logcat -c
trap 'adb logcat -d | grep -E "FATAL EXCEPTION|AndroidRuntime|sherpa-onnx|TestRunner|onnxruntime|Fatal signal" | tail -95 || true' EXIT
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w com.tiontec.yanchuan.test/androidx.test.runner.AndroidJUnitRunner | tee /tmp/results
grep -q 'OK (3 tests)' /tmp/results
python3 tools/keyboard_check.py
