#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p third_party
if [ ! -d third_party/llama.cpp/.git ]; then
    git init -q third_party/llama.cpp
    git -C third_party/llama.cpp fetch -q --depth 1 https://github.com/ggml-org/llama.cpp b12721
    git -C third_party/llama.cpp checkout -q FETCH_HEAD
fi
