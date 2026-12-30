#!/usr/bin/env python3
"""Unpacks models/ into models/ready and writes the app's models.json (name, pinned URL, size, sha256)."""
import gzip, hashlib, json, pathlib, sys
root = pathlib.Path(__file__).resolve().parent.parent
src, ready = root / "models", root / "models/ready"
ready.mkdir(exist_ok=True)
GH = "https://raw.githubusercontent.com/dkaraush"
ASR = f"{GH}/tinyasr/c2e03f26442ab2e4b9e14c3919a85eede2f86d84/models"
MT = f"{GH}/tinytranslate/7a5531ca12c0712394664dd7dc9f94d888c9a6c5/models"
BLUE = "https://huggingface.co/notmax123/BlueV3-onnx/resolve/e9fbcd90b01e0f265c176ce00533bb14fc329944"
REN = "https://huggingface.co/renikud/renikud/resolve/a59c632c8cbac0f8c63f298cad77ef3a3a2547c9"
MINE = "https://github.com/thewh1teagle/tirgo/releases/download/models-1"  # made by shrink-voice.py
SUPER = "https://huggingface.co/Supertone/supertonic-3/resolve/3cadd1ee6394adea1bd021217a0e650ede09a323"
# The recognizer files, named after their languages; the first with a language is the one used. Same list as Lang.kt.
ASR_FILES = """he en-es-it-pt en-ru-uk fr-de ar am be bg-sr-hr-bs-sl-mk bn el en-km fa gu-bn-pa-si-or-as hi-mr-ur hu-fi-et id-ms ja
ka-hy kk-ky ko ku lt-lv mn my nl-sv-no-da-is-af pl-cs-sk ro-sq ta-te-kn-ml tg th-lo tk tr-az tt-ba uz vi yue zh""".split()
asr = {}
for f in ASR_FILES:
    for l in f.split("-"): asr.setdefault(l, f)
LANGS = list(asr)
BLUE_VOICE = ("he", "en", "es", "it", "de", "ru")
SUPER_VOICE = "ar bg cs da el et fi fr hi hr hu id ja ko lt lv nl pl pt ro sk sl sv tr uk vi".split()
# file, URL, languages that need it (none: always needed)
files = [("silero_vad.onnx.gz", f"{ASR}/silero_vad.onnx.gz", ()), ("core.ttpack.gz", f"{MT}/core.ttpack.gz", ())]
files += [(f"{f}.tzf.gz", f"{ASR}/{f}.tzf.gz", [l for l in LANGS if asr[l] == f]) for f in ASR_FILES]
files += [(f"{l}{part}.ttpack.gz", f"{MT}/{l}{part}.ttpack.gz", (l,)) for l in LANGS for part in ("", "_in", "_out")]
files += [("renikud.onnx", f"{REN}/model.onnx", ("he",))]
files += [(f"small/{n}.onnx", f"{MINE}/{n}.onnx", BLUE_VOICE) for n in ("blue_text_encoder", "blue_vocoder")]
files += [(f"small/super_{n}.onnx", f"{MINE}/super_{n}.onnx", SUPER_VOICE) for n in ("duration_predictor", "text_encoder", "vector_estimator", "vocoder")]
files += [(f"super/{p.split('/')[-1]}", f"{SUPER}/{p}", SUPER_VOICE) for p in ("onnx/unicode_indexer.json", "voice_styles/F1.json", "voice_styles/M1.json")]
files += [(f"blue/{p.split('/')[-1]}", f"{BLUE}/{p}", l) for p, l in (
    ("onnx/vector_estimator.int8.onnx", BLUE_VOICE), ("onnx/duration_predictor_style.onnx", BLUE_VOICE), ("onnx/vocab.json", BLUE_VOICE),
    ("voices/noa.json", BLUE_VOICE), ("voices/adam.json", BLUE_VOICE),
    # Hebrew needs them too: Latin words inside it are read as English
    ("frontend/polyg2p_data/en.lex", ("en", "he")), ("frontend/polyg2p_data/en-large.g2p", ("en", "he")),
    ("frontend/polyg2p_data/de.lex", ("de",)), ("frontend/polyg2p_data/it.lex", ("it",)),
    ("frontend/polyg2p_data/ru_accents.lex", ("ru",)), ("frontend/polyg2p_data/ru_yo.lex", ("ru",)),
    ("frontend/polyg2p_data/ru_yo_homographs.lex", ("ru",)))]
if "--list" in sys.argv:
    for f, url, _ in files: print(f, url)
    sys.exit()
out = []
for f, url, langs in files:
    raw = (src / f).read_bytes()
    data = gzip.decompress(raw) if f.endswith(".gz") else raw
    name = f.split("/")[-1].removesuffix(".gz")
    (ready / name).write_bytes(data)
    out.append(dict(name=name, url=url, gzip=f.endswith(".gz"), download=len(raw), size=len(data),
                    sha256=hashlib.sha256(data).hexdigest(), langs=langs))
(root / "android/app/src/main/assets/models.json").write_text("[\n" + ",\n".join(json.dumps(o, separators=(",", ":")) for o in out) + "\n]\n")
size = lambda *ls: sum(o["download"] for o in out if not o["langs"] or set(ls) & set(o["langs"])) / 1e6
print(len(LANGS), "languages; Hebrew with:", ", ".join(f"{l} {size('he', l):.0f} MB" for l in LANGS if l != "he"))
