#!/usr/bin/env bash
# Monta o projeto Godot: base AGPL do ssebs (commit fixo) + os arquivos de overlay/
set -euo pipefail
AQUI="$(cd "$(dirname "$0")" && pwd)"
OUT="${1:-$AQUI/build}"
BASE="$(mktemp -d)"
git init -q "$BASE"
git -C "$BASE" fetch -q --depth 1 https://github.com/ssebs/moto-player-controller-godot a5bd7699cb58b73dd8f9a79a6e871587693b7604
git -C "$BASE" checkout -q FETCH_HEAD
mkdir -p "$OUT"
cp "$BASE/project.godot" "$BASE/icon.svg" "$BASE/icon.svg.import" "$BASE/LICENSE" "$BASE/Attributions.md" "$OUT/"
while IFS= read -r f; do
  mkdir -p "$OUT/$(dirname "$f")"
  for x in "$f" "$f.import" "$f.uid"; do [ -f "$BASE/$x" ] && cp "$BASE/$x" "$OUT/$x"; done
done < "$AQUI/arquivos.txt"
cp -r "$AQUI"/overlay/. "$OUT/"
python3 "$AQUI/ajustar.py" "$OUT/project.godot"
