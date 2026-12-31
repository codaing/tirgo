import csv, statistics, sys
with open(sys.argv[1], encoding="utf-8") as f:
    rows=list(csv.DictReader(f,delimiter="\t"))
if not rows: raise SystemExit("No committed translations")
print("Committed sentences:",len(rows))
print("Large-model completions:",sum(r["model"]=="Q4" for r in rows))
print("No synthesized audio:",sum(int(r["tts_ready_ms"])<0 for r in rows))
for k in ("queue_ms","mt_ms","tts_ms","tts_ready_ms","pss_mb"):
    x=sorted(int(r[k]) for r in rows if int(r[k])>=0)
    if x: print(f"{k}: median={statistics.median(x):.0f}, p95={x[int(.95*(len(x)-1))]}, max={max(x)}")
