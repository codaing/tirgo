#!/bin/bash
# Runs the on-phone speed test of the debug build and prints its log. Usage: bench.sh [adb serial]
S=${1:-$(adb devices | awk 'NR>1 && $2=="device"{print $1; exit}')}
adb -s "$S" logcat -c; adb -s "$S" shell input keyevent KEYCODE_WAKEUP
adb -s "$S" shell am start -n app.tirgo/.BenchActivity
for _ in $(seq 90); do sleep 1; adb -s "$S" logcat -d -s TirgoBench AndroidRuntime:E libc:F | grep -qE 'DONE|FATAL|Fatal' && break; done
adb -s "$S" logcat -d -v raw -s TirgoBench AndroidRuntime:E libc:F
