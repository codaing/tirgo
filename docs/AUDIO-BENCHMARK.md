# User recording replay benchmark

Recording fingerprint (source MP3, not committed): SHA-256 f32b4704ec9b97d233a93ddee4f1f97bfc0673a668a3358956a3624a67738449. Decoded duration 1258.289 seconds, 44.1 kHz stereo original; feed 16 kHz mono. A local WebRTC VAD (mode 2, 30 ms) marked 94.96% frames speech-like; music and background sound can inflate this. This is a sustained workload, not a verified reference transcript.

Install the debug APK from Actions, select English / Chinese, download both normal and Q4 model files, then close the app. From a computer with adb and ffmpeg, run:

```bash
bash scripts/audio-benchmark.sh '/path/to/recording.mp3' 180 fast
bash scripts/audio-benchmark.sh '/path/to/recording.mp3' 180 high
# 0 seconds replays the whole recording
```

The debug-only activity replays the audio at real-time pace through actual native ASR, translation and English TTS on the phone, with separate worker queues. It records per-turn ASR text, translation, model used, translation queue delay, inference time, first synthesized audio-ready latency, TTS compute time and PSS. The recording and transcripts stay on the device/computer. No actual speaker playback or mic echo is simulated; TTS-ready latency is not audible playback latency. This measures final-only translation, not the existing live partial policy. Compare the same audio on the same phone. A human bilingual reference is required for quality scoring; no reference transcript or completed device run is claimed. For unbounded high-quality output use the debug activity extra `--ez unlimited true` (not for everyday use).

If Android kills a forced model during app startup, the next normal launch returns to the small model rather than repeatedly trying to allocate the large model. The debug benchmark can still be killed by the OS; the script attempts to collect partial TSV output if the process stops.
