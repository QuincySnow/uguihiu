#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
OUT="$ROOT/build/test"
rm -rf "$OUT"
mkdir -p "$OUT"
javac --release 11 -d "$OUT" "$ROOT/app/src/com/uguihiu/lock/Schedule.java" "$ROOT/tools/TestCore.java"
java -cp "$OUT" TestCore
