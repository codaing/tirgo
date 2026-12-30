#!/bin/bash
# Streams the unpacked models into the installed debug app, so it has nothing to download. Usage: push-models.sh [adb serial]
set -euo pipefail
cd "$(dirname "$0")/.."
S=${1:-$(adb devices | awk 'NR>1 && $2=="device"{print $1; exit}')}
A=app.tirgo
adb -s "$S" shell run-as $A mkdir -p files/models
COPYFILE_DISABLE=1 tar cf - --no-xattrs -C models/ready . | adb -s "$S" exec-in run-as $A tar xf - -C files/models
adb -s "$S" shell run-as $A ls files/models | wc -l
