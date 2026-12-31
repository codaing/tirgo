"""Download only required MT packs, verifying pinned manifest hashes."""
import gzip, hashlib, json, pathlib, urllib.request
root = pathlib.Path(__file__).resolve().parents[2]
manifest = json.loads((root / "android/app/src/main/assets/models.json").read_text())
out = root / "bench/quality/models"
out.mkdir(parents=True, exist_ok=True)
names = {"core.ttpack"} | {f"{lang}{suffix}.ttpack" for lang in ("en", "ja") for suffix in ("", "_in", "_out")}
for item in manifest:
    name = item["name"]
    if name not in names:
        continue
    with urllib.request.urlopen(item["url"], timeout=120) as response:
        data = response.read()
    if item.get("gzip"):
        data = gzip.decompress(data)
    assert len(data) == item["size"] and hashlib.sha256(data).hexdigest() == item["sha256"], name
    (out / name).write_bytes(data)
    names.remove(name)
    print(f"verified {name}: {len(data)} bytes")
assert not names, names
