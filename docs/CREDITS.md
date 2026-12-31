# Credits and licences

Tirgo's own code is Apache-2.0. It stands on these projects:

| Part | Project | Licence |
|---|---|---|
| Speech recognition | [tinyasr](https://github.com/dkaraush/tinyasr), with a small latency patch (`native/patches`) | Apache-2.0 |
| Translation | [tinytranslate](https://github.com/dkaraush/tinytranslate) | Apache-2.0 |
| Voice: Hebrew, English, Spanish, Italian, German, Russian | [BlueTTS](https://huggingface.co/notmax123/BlueV3-onnx), with weights [converted to 8 bits](https://github.com/thewh1teagle/tirgo/releases/tag/models-1) | Code MIT. Vocoder weights OpenRAIL-M: use restrictions apply. Voices CC BY 4.0, from LibriTTS-R |
| Voice: 26 more languages | [Supertonic 3](https://huggingface.co/Supertone/supertonic-3), with weights [converted to 8 bits](https://github.com/thewh1teagle/tirgo/releases/tag/models-1) | Code MIT. Weights OpenRAIL-M: use restrictions apply |
| Hebrew phonemes | [ReNikud](https://huggingface.co/renikud/renikud) | CC BY 4.0 |
| Other phonemes | [polyg2p](https://pypi.org/project/polyg2p/) | Apache-2.0 |
| Inference | [ONNX Runtime](https://onnxruntime.ai) | MIT |
| Flags | [Circle Flags](https://github.com/HatScripts/circle-flags) | MIT |
| Typeface | [Heebo](https://github.com/OdedEzer/heebo) | OFL 1.1 |
| Handwriting | [Gveret Levin](https://github.com/AlefAlefAlef/gveret-levin) | OFL 1.1 |

Optional quality mode: [Tencent Hy-MT3-1.8B GGUF](https://huggingface.co/tencent/Hy-MT3-1.8B-GGUF) (Apache-2.0), [llama.cpp](https://github.com/ggml-org/llama.cpp) (MIT). Model download is pinned by revision, size and SHA-256. See docs/HYBRID.md.
