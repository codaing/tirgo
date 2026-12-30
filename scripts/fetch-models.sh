#!/bin/bash
# Downloads every model file named by make-manifest.py into models/ (about 2 GB), then writes the app's models.json.
set -euo pipefail
cd "$(dirname "$0")/.."
get() { [ -s "models/$1" ] || { mkdir -p "$(dirname "models/$1")"; curl -sfL --retry 5 -o "models/$1.part" "$2" && mv "models/$1.part" "models/$1"; } || { echo "failed: $1"; return 1; }; }
export -f get
python3 scripts/make-manifest.py --list | xargs -P 8 -n 2 bash -c 'get "$0" "$1"'
python3 scripts/make-manifest.py
