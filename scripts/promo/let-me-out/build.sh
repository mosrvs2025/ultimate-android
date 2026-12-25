#!/usr/bin/env bash
# "Let me out": the 30 second 3D short, 1080x1920 at 60 fps. About ten minutes on four cores, no graphics card needed.
# Needs: node with playwright, python3 (numpy, onnxruntime, faster-whisper), ffmpeg, imagemagick, and kokoro.onnx in the work folder
# (the model AlfieVoice.kt downloads). Usage: build.sh WORK_FOLDER
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); export REPO=$(cd "$here/../../.." && pwd) WORK=$(cd "$1" && pwd); cd "$WORK"
python3 "$here/say.py"; python3 "$here/mix.py"
ffmpeg -v error -y -i mix.wav -af loudnorm=I=-14:TP=-1.2:LRA=9 -ar 48000 final.wav
mkdir -p tex; for f in "$REPO"/docs/screenshots/*.png; do read -r w h < <(identify -format '%w %h\n' "$f"); if [ $((h*10)) -gt $((w*18)) ]; then convert "$f" -background '#0b0f18' -alpha remove -resize 270x "tex/$(basename "${f%.png}").jpg"; fi; done
[ -d node_modules/three ] || npm i --prefix . three esbuild
NODE_PATH=node_modules npx esbuild "$here/main.js" --bundle --outfile=bundle.js --log-level=error
for i in 0 1 2 3; do node "$here/shoot.js" frames $i/4 frames & done; wait
ffmpeg -v error -y -framerate 60 -i frames/%05d.jpg -i final.wav -c:v libx264 -preset slow -crf 17 -pix_fmt yuv420p -color_primaries bt709 -color_trc bt709 -colorspace bt709 -vf scale=out_color_matrix=bt709:out_range=tv -c:a aac -b:a 256k -shortest -movflags +faststart let-me-out.mp4
