"""Compare stronger translation models using their documented Chinese prompts and optional prior context."""
import csv, hashlib, json, pathlib, subprocess, sys, time, urllib.request
from huggingface_hub import model_info, hf_hub_download

server_path, variant = sys.argv[1:]
specs = {
    "hy15-q4": ("tencent/HY-MT1.5-1.8B-GGUF", "Q4_K_M.gguf"),
    "hy3-q4": ("tencent/Hy-MT3-1.8B-GGUF", "Hy-MT3-1.8B-Q4_K_M.gguf"),
}
repo, name = specs[variant]
info = model_info(repo)
name, = [f.rfilename for f in info.siblings if f.rfilename.lower().endswith(name.lower())]
model = pathlib.Path(hf_hub_download(repo, name, revision=info.sha))
out = pathlib.Path("results"); out.mkdir(exist_ok=True)
with model.open("rb") as f:
    digest = hashlib.file_digest(f,"sha256").hexdigest()
(out/"model.json").write_text(json.dumps({"repo":repo,"revision":info.sha,"file":name,"bytes":model.stat().st_size,"sha256":digest,"runtime":"llama.cpp b12721","threads":2},indent=2))
root = pathlib.Path(__file__).resolve().parent
url="http://127.0.0.1:8080"
def request(path, payload=None):
    req=urllib.request.Request(url+path,data=json.dumps(payload).encode() if payload is not None else None,headers={"Content-Type":"application/json"})
    with urllib.request.urlopen(req,timeout=180) as r:
        return json.load(r)
def translate(pair, text, context, mode):
    target = "英语" if pair=="zh-en" else "中文"
    prompt = f"将以下文本翻译为{target}，注意只需要输出翻译后的结果，不要额外解释：\n\n{text}"
    if mode=="context":
        if variant=="hy3-q4":
            prompt=f"〖背景信息〗\n{context}\n\n请结合背景信息将以下文本翻译为{target}。\n\n〖待翻译文本〗\n{text}"
        else:
            prompt=f"{context}\n参考上面的信息，把下面的文本翻译成{target}，注意不需要翻译上文，也不要额外解释：\n{text}"
    start=time.perf_counter()
    r=request("/v1/chat/completions",{"messages":[{"role":"user","content":prompt}],"temperature":0,"max_tokens":192,"seed":42,"cache_prompt":False,"top_k":20,"top_p":0.6,"repeat_penalty":1.05})
    ms=(time.perf_counter()-start)*1000
    choice=r["choices"][0]
    return (choice["message"].get("content") or "").strip(),ms,choice.get("finish_reason","")
with (out/"server.log").open("w") as log:
    server=subprocess.Popen([server_path,"-m",str(model),"-t","2","-c","1024","-ngl","0","--host","127.0.0.1","--port","8080","--parallel","1","--jinja"],stdout=log,stderr=log)
    try:
        deadline=time.monotonic()+180
        while time.monotonic()<deadline:
            if server.poll() is not None: raise RuntimeError("llama server exited")
            try:
                if request("/health").get("status")=="ok": break
            except OSError: time.sleep(1)
        else: raise RuntimeError("server not ready")
        for pair in ("zh-en","en-zh"):
            with (root/f"{pair}.tsv").open(encoding="utf-8") as f:
                cases=list(csv.DictReader(f,delimiter="\t"))
            translate(pair,cases[0]["source"],"","plain")
            with (out/f"{pair}-{variant}.tsv").open("w",encoding="utf-8",newline="") as f:
                w=csv.writer(f,delimiter="\t",lineterminator="\n")
                w.writerow(["id","mode","ms","first_partial","spoken","hypothesis","reference","finish_reason","source","context"])
                for case in cases:
                    for mode in (["plain","context"] if case["context"] else ["plain"]):
                        hyp,ms,reason=translate(pair,case["source"],case["context"],mode)
                        w.writerow([case["id"],variant+"-"+mode,f"{ms:.3f}","-",""," ".join(hyp.split()),case["reference"],reason,case["source"],case["context"]])
                        f.flush()
    finally:
        server.terminate()
        server.wait(timeout=30)
