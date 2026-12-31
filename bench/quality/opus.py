"""Evaluate dedicated Marian models quantized to int8; CPU only, no cloud inference."""
import csv
import json
import pathlib
import sys
import tempfile
import time

import ctranslate2
from huggingface_hub import model_info, snapshot_download
from transformers import AutoTokenizer

pair, output = sys.argv[1:]
models = {"zh-en": "Helsinki-NLP/opus-mt-zh-en", "en-zh": "Helsinki-NLP/opus-mt-en-zh"}
root = pathlib.Path(__file__).resolve().parent
with (root / f"{pair}.tsv").open(encoding="utf-8") as f:
    cases = list(csv.DictReader(f, delimiter="\t"))

model_id = models[pair]
revision = model_info(model_id).sha
snapshot = snapshot_download(model_id, revision=revision, allow_patterns=["*.json", "*.spm", "*.safetensors", "pytorch_model.bin", "README.md"])
tokenizer = AutoTokenizer.from_pretrained(snapshot, local_files_only=True, trust_remote_code=False)

with tempfile.TemporaryDirectory() as tmp:
    model_path = pathlib.Path(tmp) / "int8"
    ctranslate2.converters.TransformersConverter(snapshot, copy_files=["source.spm", "target.spm", "vocab.json"]).convert(str(model_path), quantization="int8")
    size = sum(p.stat().st_size for p in model_path.rglob("*") if p.is_file())
    translator = ctranslate2.Translator(str(model_path), device="cpu", compute_type="int8", inter_threads=1, intra_threads=2)
    print(json.dumps({"model": model_id, "revision": revision, "quantized_bytes": size, "compute_type": translator.compute_type, "threads": 2}), file=sys.stderr)
    path = pathlib.Path(output)
    path.with_suffix(".json").write_text(json.dumps({"model": model_id, "revision": revision, "quantized_bytes": size, "compute_type": translator.compute_type}, indent=2))
    with path.open("w", encoding="utf-8", newline="") as f:
        writer = csv.writer(f, delimiter="\t", lineterminator="\n")
        writer.writerow(["id", "mode", "ms", "first_partial", "spoken", "hypothesis", "reference"])
        def translate(text, beam):
            if pair == "en-zh":
                supported = set(tokenizer.supported_language_codes)
                tag = next(t for t in (">>cmn_Hans<<", ">>cmn<<", ">>zhs<<", ">>zh_CN<<", ">>zh<<") if t in supported)
                text = tag + " " + text
            tokens = tokenizer.convert_ids_to_tokens(tokenizer.encode(text))
            result = translator.translate_batch([tokens], beam_size=beam, max_decoding_length=128)[0].hypotheses[0]
            return tokenizer.decode(tokenizer.convert_tokens_to_ids(result), skip_special_tokens=True)
        for beam in (1, 4):
            translate(cases[0]["source"], beam)
            for _ in range(2):
                for case in cases:
                    t = time.perf_counter()
                    hypothesis = translate(case["source"], beam)
                    ms = (time.perf_counter()-t)*1000
                    writer.writerow([case["id"], f"opus-int8-beam{beam}", f"{ms:.3f}", "-", "", hypothesis.replace("\n"," ").replace("\t"," "), case["reference"]])
