# Translation quality lab

Baseline: fork main at a3af110454022d1a2da4c16b6a020b325745f76a, with the v0.3.0 translation weights.

The experiment tests a more conservative live prefix policy: three distinct agreeing hypotheses, duplicate suppression, reset on source revisions, and the ordinary sentence decoder when no prefix has been spoken. No extra model weights are needed. It may delay first speech; this is experimental, not a proven improvement.

Run the Translation quality lab workflow on quality-lab. The translation job compares baseline/candidate streaming with beam 1/4/6/8 sentence decoding in both English/Japanese directions. Results include raw hypotheses, spoken chunks, per-case CPU timing, first partial index and diagnostic character F-score (not semantic accuracy). The Android job attempts to build an installable APK. The desktop runner cannot establish phone latency, memory or battery use. Do not compare total streaming compute time against one-shot decoding.

Review errors in negation, numbers, names, politeness and omissions manually before selecting a policy. Expand to other languages and recorded ASR before promotion. Next experiments: pair-specific quantized Marian/OPUS-MT, stronger sentence-final translation as an optional backend, and language-specific lookahead. Keep baseline as fallback; do not change model downloads or replace the default engine without evidence.
