#!/usr/bin/env bash
set -euo pipefail
android_dir=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)
bash "$android_dir/scripts/build-core.sh"
python3 "$android_dir/scripts/build-apk.py"
