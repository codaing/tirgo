#!/bin/bash
# Fetches the engines' source at the exact versions this app was built with.
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p third_party && cd third_party
at() { # repository, commit
    local d; d=$(basename "$1")
    [ -d "$d" ] && return
    git init -q "$d"
    git -C "$d" fetch -q --depth 1 "https://github.com/$1" "$2"
    git -C "$d" checkout -q FETCH_HEAD
}
if [ ! -d tinyasr ]; then
    at dkaraush/tinyasr c2e03f26442ab2e4b9e14c3919a85eede2f86d84
    git -C tinyasr apply "$PWD/../native/patches/tinyasr-latency.patch" # closes a sentence after 0.8 s of silence, not 3 s
fi
if [ ! -d tinytranslate ]; then
    at dkaraush/tinytranslate 7a5531ca12c0712394664dd7dc9f94d888c9a6c5
    git -C tinytranslate apply "$PWD/../native/patches/tinytranslate-prefix.patch" # continues a translation that was partly said
fi
if [ ! -d polyg2p-0.1.0 ]; then
    curl -fsSL -o polyg2p.tar.gz https://files.pythonhosted.org/packages/d6/d2/2cccb816329fa7b9a12ad9b21903f3e5c5196421d6f41d85e11ece911b0a/polyg2p-0.1.0.tar.gz
    echo "ff0e775e47548272b2ee62d4c79632fe0afbc8d6eddc63578d4b3c5085e65aad  polyg2p.tar.gz" | shasum -a 256 -c -
    tar xf polyg2p.tar.gz && rm polyg2p.tar.gz
fi
echo "engines ready"
