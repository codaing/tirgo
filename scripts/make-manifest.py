#!/usr/bin/env python3
"""Unpacks models/ into models/ready and writes the app's models.json (name, pinned URL, size, sha256)."""
import gzip, hashlib, json, pathlib
root = pathlib.Path(__file__).resolve().parent.parent
src, ready = root / "models", root / "models/ready"
ready.mkdir(exist_ok=True)
GH = "https://raw.githubusercontent.com/dkaraush"
ASR = f"{GH}/tinyasr/c2e03f26442ab2e4b9e14c3919a85eede2f86d84/models"
MT = f"{GH}/tinytranslate/7a5531ca12c0712394664dd7dc9f94d888c9a6c5/models"
BLUE = "https://huggingface.co/notmax123/BlueV3-onnx/resolve/e9fbcd90b01e0f265c176ce00533bb14fc329944"
REN = "https://huggingface.co/renikud/renikud/resolve/a59c632c8cbac0f8c63f298cad77ef3a3a2547c9"
LANGS = ("he", "en", "es", "it", "de", "ru")
# file, URL, languages that need it (none: always needed)
files = [("silero_vad.onnx.gz", f"{ASR}/silero_vad.onnx.gz", ()), ("core.ttpack.gz", f"{MT}/core.ttpack.gz", ())]
files += [(f"{f}.tzf.gz", f"{ASR}/{f}.tzf.gz", l) for f, l in (
    ("he", ("he",)), ("en-es-it-pt", ("en", "es", "it")), ("fr-de", ("de",)), ("en-ru-uk", ("ru",)))]
files += [(f"{l}{part}.ttpack.gz", f"{MT}/{l}{part}.ttpack.gz", (l,)) for l in LANGS for part in ("", "_in", "_out")]
files += [("renikud.onnx", f"{REN}/model.onnx", ("he",))]
files += [(f"blue/{p.split('/')[-1]}", f"{BLUE}/{p}", l) for p, l in (
    ("onnx/vector_estimator.int8.onnx", ()), ("onnx/vocoder.onnx", ()), ("onnx/text_encoder.onnx", ()),
    ("onnx/duration_predictor_style.onnx", ()), ("onnx/vocab.json", ()), ("voices/noa.json", ()), ("voices/adam.json", ()),
    # Hebrew needs them too: Latin words inside it are read as English
    ("frontend/polyg2p_data/en.lex", ("en", "he")), ("frontend/polyg2p_data/en-large.g2p", ("en", "he")),
    ("frontend/polyg2p_data/de.lex", ("de",)), ("frontend/polyg2p_data/it.lex", ("it",)),
    ("frontend/polyg2p_data/ru_accents.lex", ("ru",)), ("frontend/polyg2p_data/ru_yo.lex", ("ru",)),
    ("frontend/polyg2p_data/ru_yo_homographs.lex", ("ru",)))]
out = []
for f, url, langs in files:
    raw = (src / f).read_bytes()
    data = gzip.decompress(raw) if f.endswith(".gz") else raw
    name = f.split("/")[-1].removesuffix(".gz")
    (ready / name).write_bytes(data)
    out.append(dict(name=name, url=url, gzip=f.endswith(".gz"), download=len(raw), size=len(data),
                    sha256=hashlib.sha256(data).hexdigest(), langs=langs))
(root / "android/app/src/main/assets/models.json").write_text(json.dumps(out, indent=1))
mb = lambda keep: sum(o["download"] for o in out if keep(o["langs"])) / 1e6
print(f"always {mb(lambda l: not l):.0f} MB;", ", ".join(f"{x} {mb(lambda l: x in l):.0f} MB" for x in LANGS))
