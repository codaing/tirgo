# ARM64 benchmark

Uses the same C++ bridge and official pinned Q4 weights as the proposed Android app. Runs the 40 original Mandarin/English cases on GitHub's ARM64 Linux runner with 2 and 4 threads, recording median translation time, load time, peak process RSS and CPU details. Peak RSS includes the native model and process, not the complete Android app (ASR, TTS, UI, OS). A server ARM CPU is not a phone; do not treat the numbers as mobile performance or thermal measurements.
