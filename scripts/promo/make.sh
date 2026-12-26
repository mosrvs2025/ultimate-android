#!/usr/bin/env bash
# Makes the two short videos and the looping previews the README shows, from the app's own pictures and voices:
#   scripts/promo/make.sh OUT_DIR
# Needs ffmpeg, Node with Playwright, and Python with numpy and onnxruntime. The voice model (92 MB) is fetched once into OUT_DIR.
set -euo pipefail
root=$(cd "$(dirname "$0")/../.." && pwd); mkdir -p "$1"; out=$(cd "$1" && pwd); cd "$out"
ln -sfn "$root/app" app; ln -sfn "$root/docs" docs; cp "$root"/scripts/promo/{say,mix,music}.py .
[ -s kokoro.onnx ] || curl -fsSL -o kokoro.onnx "$(grep -rhoE 'https://[^"]*Kokoro[^"]*\.onnx' app/src/main/java | head -1)"
python3 say.py; python3 mix.py; python3 music.py
film() { # name, frames, sound, lines
  local a pids=() n=$2 k=${JOBS:-3}; rm -rf "f_$1"; mkdir "f_$1"
  for ((a = 0; a < k; a++)); do LINES="$4" node "$root/scripts/promo/shoot.js" $((n * a / k)) $((n * (a + 1) / k)) "f_$1" & pids+=($!); done
  for a in "${pids[@]}"; do wait "$a"; done
  [ "$(ls "f_$1" | wc -l)" = "$n" ]
  ffmpeg -v error -y -framerate 30 -i "f_$1/%05d.jpg" -i "$3" -c:v libx264 -preset slow -crf 21 -pix_fmt yuv420p -c:a aac -b:a 160k -movflags +faststart -shortest "$1.mp4"
}
film alfie-short 519 short.wav tl.json
film ultimate-tour 690 music.wav ""
# What the README shows: a small looping picture without sound, and a film small enough to keep in the repository.
for v in alfie-short ultimate-tour; do
  ffmpeg -v error -y -i $v.mp4 -vf scale=720:-2 -c:v libx264 -preset slow -crf 27 -pix_fmt yuv420p -c:a aac -b:a 112k -movflags +faststart readme-$v.mp4
  ffmpeg -v error -y -i $v.mp4 -vf fps=12,scale=360:-2:flags=lanczos -c:v libwebp_anim -loop 0 -q:v 48 -compression_level 5 readme-$v.webp
done
