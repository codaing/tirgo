"""Compare official Q4 with smaller requantizations and a conversational style prompt."""
import csv, hashlib, json, pathlib, subprocess, sys, time, urllib.request
from huggingface_hub import hf_hub_download

server_path, quantize_path, variant = sys.argv[1:]
root=pathlib.Path(__file__).resolve().parent
repo="tencent/Hy-MT3-1.8B-GGUF"
revision="02969629feae5b30a9c084179517a5de188f8862"
out=pathlib.Path("results"); out.mkdir(exist_ok=True)
file="Hy-MT3-1.8B-Q4_K_M.gguf" if variant=="Q4_K_M" else "Hy-MT3-1.8B-Q8_0.gguf"
original=pathlib.Path(hf_hub_download(repo,file,revision=revision))
def sha(path):
    with path.open("rb") as f: return hashlib.file_digest(f,"sha256").hexdigest()
source_sha=sha(original)
assert source_sha=="03e246991a57d31fe01ac203331e032eabd327ffd0098e570411b811f6119af8"
if variant=="Q4_K_M":
    assert source_sha=="bae6e591103654ff43ef0de7d1492f6e6df1f955505f6bb2cc52e86fc399a942"
    model=original
else:
    model=pathlib.Path(f"compact-{variant}.gguf")
    subprocess.run([quantize_path,"--allow-requantize",str(original),str(model),variant,"2"],check=True)
assert sha(model)=="8b7747602b7ac07a20f4586dc73ac0c1949a2f8d99258de7922e2488980de33d", "requantized model hash differs from holdout run"
(out/"model.json").write_text(json.dumps({"repo":repo,"revision":revision,"source":file,"source_sha256":source_sha,"quantization":variant,"bytes":model.stat().st_size,"sha256":sha(model),"runtime":"b12721","threads":2},indent=2))
url="http://127.0.0.1:8080"
def request(path,payload=None):
    req=urllib.request.Request(url+path,data=json.dumps(payload).encode() if payload is not None else None,headers={"Content-Type":"application/json"})
    with urllib.request.urlopen(req,timeout=180) as r: return json.load(r)
def translate(pair,text,style):
    target="中文" if pair=="en-zh" else "英语"
    prompt=f"将以下文本翻译为{target}，注意只需要输出翻译后的结果，不要额外解释：\n\n{text}"
    if style:
        prompt=f"请将以下文本翻译为{target}。注意翻译的风格要严格符合〖自然、地道的日常口语〗，准确保留原文含义、数字、否定和语气，只输出译文，不要解释。\n\n{text}"
    start=time.perf_counter()
    r=request("/v1/chat/completions",{"messages":[{"role":"user","content":prompt}],"temperature":0,"max_tokens":192,"seed":42,"cache_prompt":False,"top_k":20,"top_p":0.6,"repeat_penalty":1.05})
    choice=r["choices"][0]
    return (" ".join((choice["message"].get("content") or "").split()),(time.perf_counter()-start)*1000,choice.get("finish_reason",""))
with (out/"server.log").open("w") as log:
    server=subprocess.Popen([server_path,"-m",str(model),"-t","2","-c","1024","-ngl","0","--host","127.0.0.1","--port","8080","--parallel","1","--jinja"],stdout=log,stderr=log)
    try:
        deadline=time.monotonic()+180
        while time.monotonic()<deadline:
            if server.poll() is not None: raise RuntimeError("server exited")
            try:
                if request("/health").get("status")=="ok": break
            except OSError: time.sleep(1)
        else: raise RuntimeError("server not ready")
        for pair in ("zh-en","en-zh"):
            with (root/f"{pair}.tsv").open(encoding="utf-8") as f:
                cases=list(csv.DictReader(f,delimiter="\t"))
            translate(pair,cases[0]["source"],False)
            with (out/f"{pair}-{variant}.tsv").open("w",encoding="utf-8",newline="") as f:
                w=csv.writer(f,delimiter="\t",lineterminator="\n")
                w.writerow(["id","mode","ms","first_partial","spoken","hypothesis","reference","source","finish_reason"])
                for case in cases:
                    for style in (False,True):
                        hyp,ms,reason=translate(pair,case["source"],style)
                        w.writerow([case["id"],variant+("-spoken" if style else "-plain"),f"{ms:.3f}","-","",hyp,case["reference"],case["source"],reason])
                        f.flush()
    finally:
        if server.poll() is None: server.terminate()
        server.wait(timeout=30)
