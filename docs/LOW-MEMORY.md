# Low-memory Q4 experiment

Same pinned Q4 model on the same ARM64 Linux runner, with four threads. Compare stock mmap with extra weight buffer repacking disabled and a smaller physical batch of 64. Both use 1024 context and 512 logical batch. Record peak RSS and per-direction quality/speed. The prior generic runtime peaked around 1.8 GB while dotprod+KleidiAI peaked around 2.9 GB. Smaller memory footprint may come at the cost of slower inference. No Android deployment until measured. This test is independent of the force-mode APK.
