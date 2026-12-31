"""Diagnostic chrF and latency; not a semantic or device-performance acceptance test."""
import csv, statistics, sys
from collections import Counter, defaultdict

def chrf(hyp, ref):
    h, r = "".join(hyp.split()), "".join(ref.split())
    scores = []
    for n in range(1, 7):
        a, b = (Counter(s[i:i+n] for i in range(len(s)-n+1)) for s in (h, r))
        if not a or not b:
            continue
        match = sum((a & b).values())
        p, q = match/sum(a.values()), match/sum(b.values())
        scores.append(5*p*q/(4*p+q) if p+q else 0)
    return 100*statistics.mean(scores) if scores else 0

for file in sys.argv[1:]:
    groups = defaultdict(list)
    with open(file, encoding="utf-8") as f:
        for row in csv.DictReader(f, delimiter="\t"):
            groups[row["mode"]].append(row)
    print(f"\n### {file}\n")
    print("| Mode | Mean chrF | Median ms | Pre-final speech cases |")
    print("|---|---:|---:|---:|")
    for mode, rows in groups.items():
        score = statistics.mean(chrf(r["hypothesis"],r["reference"]) for r in rows)
        ms = statistics.median(float(r["ms"]) for r in rows)
        early = sum(r["first_partial"] != "-" for r in rows)
        print(f"| {mode} | {score:.2f} | {ms:.2f} | {early}/{len(rows)} |")
    print("\nStreaming latency is total decoding time across simulated partials; not comparable to single-sentence beam latency.")
