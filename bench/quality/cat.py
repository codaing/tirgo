"""Test CAT-Translate Q4 on a CPU llama.cpp server bound to localhost."""
import csv
import json
import pathlib
import subprocess
import sys
import time
import urllib.request
from huggingface_hub import model_info, hf_hub_download

root = pathlib.Path(__file__).resolve().parent
out = pathlib.Path("results")
out.mkdir(exist_ok=True)
repo = "mmnga-o/CAT-Translate-0.8b-gguf"
info = model_info(repo)
name, = [f.rfilename for f in info.siblings if f.rfilename.lower().endswith("q4_k_m.gguf")]
model = pathlib.Path(hf_hub_download(repo, name, revision=info.sha))
(out / "cat-model.json").write_text(json.dumps({"model": repo, "revision": info.sha, "file": name, "bytes": model.stat().st_size, "threads": 2, "llama_cpp": "b6500"}, indent=2))
url = "http://127.0.0.1:8080"
def request(path, payload=None):
    data = json.dumps(payload).encode() if payload is not None else None
    req = urllib.request.Request(url+path, data=data, headers={"Content-Type":"application/json"})
    with urllib.request.urlopen(req, timeout=180) as r:
        return json.load(r)
with (out / "cat-server.log").open("w") as log:
    server = subprocess.Popen([sys.argv[1], "-m", str(model), "-t", "2", "-c", "512", "-ngl", "0", "--host", "127.0.0.1", "--port", "8080", "--parallel", "1"], stdout=log, stderr=log)
    try:
        deadline = time.monotonic()+120
        while time.monotonic() < deadline:
            if server.poll() is not None:
                raise RuntimeError("llama-server exited")
            try:
                if request("/health").get("status") == "ok":
                    break
            except OSError:
                time.sleep(1)
        else:
            raise RuntimeError("llama-server did not become ready")
        for pair in ("en-ja", "ja-en"):
            src, tgt = ("English", "Japanese") if pair == "en-ja" else ("Japanese", "English")
            with (root / f"{pair}.tsv").open(encoding="utf-8") as f:
                cases = list(csv.DictReader(f, delimiter="\t"))
            def translate(text):
                prompt = f"Translate the following {src} text into {tgt}.\n\n{text}"
                r = request("/v1/chat/completions", {"messages":[{"role":"user","content":prompt}], "temperature":0, "max_tokens":128, "seed":42, "cache_prompt":False})
                return r["choices"][0]["message"]["content"].strip()
            translate(cases[0]["source"])
            with (out / f"{pair}-cat.tsv").open("w", encoding="utf-8", newline="") as f:
                writer = csv.writer(f, delimiter="\t", lineterminator="\n")
                writer.writerow(["id","mode","ms","first_partial","spoken","hypothesis","reference"])
                for _ in range(3):
                    for case in cases:
                        start = time.perf_counter()
                        hyp = translate(case["source"])
                        ms = (time.perf_counter()-start)*1000
                        writer.writerow([case["id"], "cat-q4", f"{ms:.3f}", "-", "", " ".join(hyp.splitlines()).replace("\t"," "), case["reference"]])
                        f.flush()
    finally:
        server.terminate()
        server.wait(timeout=30)
