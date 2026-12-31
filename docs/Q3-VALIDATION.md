# Q3 validation

Reproduce the 951,021,664-byte Q3_K_M file by requantizing the official Q8_0 with the pinned llama.cpp runtime and verify both hashes. Evaluate original 40 Mandarin–English cases, with original and conversational style prompts. The holdout results were promising but this additional test checks critical numeric errors, idioms, negation and speaker intent before considering Q3 for deployment. No model weights are published by this workflow.
