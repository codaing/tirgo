# ARM optimization experiment

Compare the existing armv8-a CPU kernel, armv8.2-a+dotprod, and the same dotprod build with KleidiAI enabled. Same model, cases, thread count and runner. This is not an Android device benchmark. Optimized instruction sets must be gated by runtime hardware capability checks before deployment. No shipping code changes in this branch.
