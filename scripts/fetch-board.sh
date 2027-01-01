#!/usr/bin/env bash
# Builds Board from Lumen (https://github.com/mosrvs2025/excalidraw: an AI canvas on the Excalidraw component, MIT) at a
# pinned commit into app/src/vision/assets/board. Nothing of it is kept in this repository. Needs git, node and npm.
set -euo pipefail
cd "$(dirname "$0")/.."
REV=31ca00e4d26d3d3b6c8a9661688f9d8f5fc0bf84
OUT="$PWD/app/src/vision/assets/board"
[ -f "$OUT/rev" ] && [ "$(cat "$OUT/rev")" = "$REV" ] && [ -f "$OUT/index.html" ] && exit 0
T="$(mktemp -d)"; trap 'rm -rf "$T"' EXIT
git init -q "$T/lumen"; cd "$T/lumen"
git remote add origin https://github.com/mosrvs2025/excalidraw
git fetch -q --depth 1 origin "$REV"; git checkout -q FETCH_HEAD
# It is served from a folder, not from the top of a website, both on the phone and to a computer.
sed -i 's|window.EXCALIDRAW_ASSET_PATH = "/";|window.EXCALIDRAW_ASSET_PATH = new URL("./", document.baseURI).href;|' index.html
sed -i 's|`${location.origin}/ocr`|new URL("ocr", document.baseURI).href|' src/ocr/ocr.ts
grep -q 'new URL("./"' index.html; grep -q 'new URL("ocr"' src/ocr/ocr.ts
npm ci --no-audit --no-fund --loglevel=error
npx vite build --base=./ --logLevel=warn
# Left out: the installable-website parts, and a 13 MB Chinese font (the phone has its own).
rm -rf dist/sw.js dist/manifest.webmanifest dist/icon-512.png dist/icon-192.png dist/fonts/Xiaolai
rm -rf "$OUT"; mkdir -p "$(dirname "$OUT")"; cp -r dist "$OUT"; # Android packaging unpacks and renames ".gz" assets, so it is stored under another name (BoardTool serves it back).
mv "$OUT/ocr/lang/eng.traineddata.gz" "$OUT/ocr/lang/eng.traineddata.gz.bin"; echo "$REV" > "$OUT/rev"
echo "board: $(du -sh "$OUT" | cut -f1)"
