#!/usr/bin/env bash
# Run against a connected Android phone with a debug APK and downloaded Chinese/English weights.
set -euo pipefail
audio="${1:?Usage: scripts/audio-benchmark.sh AUDIO [SECONDS, 0=all] [fast|high]}"
seconds="${2:-0}"
mode="${3:-fast}"
case "$mode" in fast) high=false;; high) high=true;; *) exit 2;; esac
[[ "$seconds" =~ ^[0-9]+$ ]]
tmp=$(mktemp)
trap 'rm -f "$tmp"' EXIT
ffmpeg -v error -y -i "$audio" -vn -ar 16000 -ac 1 -f s16le "$tmp"
adb shell am force-stop app.tirgo
adb shell run-as app.tirgo mkdir -p files/bench
adb exec-in "run-as app.tirgo sh -c 'cat > files/bench/input.pcm'" < "$tmp"
adb shell run-as app.tirgo rm -f "files/bench/$mode.tsv"
adb logcat -c
adb shell am start -n app.tirgo/.AudioBenchActivity --ez high "$high" --ei seconds "$seconds"
echo "Replay is paced in real time; leave the screen on. Ctrl-C stops log collection, not the device benchmark."
sleep 3
while ! adb logcat -d -s TirgoAudioBench | grep -qE 'DONE|FAILED'; do
    if ! adb shell pidof app.tirgo >/dev/null; then
        echo "Benchmark process stopped (possible memory pressure); collecting partial results." >&2
        break
    fi
    sleep 3
done
adb logcat -d -s TirgoAudioBench AndroidRuntime:E libc:F
adb exec-out run-as app.tirgo cat "files/bench/$mode.tsv" > "audio-$mode.tsv"
python3 scripts/audio-benchmark-summary.py "audio-$mode.tsv"
