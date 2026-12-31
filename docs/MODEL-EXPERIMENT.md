# Dedicated quantized translation models

Run Quantized model comparison on quality-models to compare Helsinki-NLP/opus-mt-ja-en and Helsinki-NLP/opus-mt-en-jap (Apache-2.0) against tinytranslate. Both models are converted to CTranslate2 INT8 in CI; the resolved model revision and actual model bytes are recorded. Inference is local to the CPU runner, with two threads per engine, warmup, and three repeats per sentence. No models or data are uploaded to an inference provider.

This is a desktop feasibility study only. CTranslate2 is not integrated into the Android app, and conversion sizes exclude the inference library and runtime RAM. If quality improves substantially, evaluate a mobile ONNX export or native backend, then verify on ARM64. Do not replace tinytranslate based solely on chrF or these small exploratory cases.
