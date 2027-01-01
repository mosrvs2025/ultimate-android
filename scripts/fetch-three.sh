#!/usr/bin/env bash
# three.js (MIT), the few parts Lanefall draws with, bundled into one file at a pinned version. Nothing of it is kept in
# this repository. Needs node and npm.
set -euo pipefail
cd "$(dirname "$0")/.."
VER=0.188.0
OUT="$PWD/app/src/vision/assets/lanefall-three.js"
[ -f "$OUT" ] && head -1 "$OUT" | grep -q "three $VER" && exit 0
T="$(mktemp -d)"; trap 'rm -rf "$T"' EXIT; cd "$T"
npm init -y >/dev/null; npm i --no-audit --no-fund --loglevel=error "three@$VER" esbuild@0.25.5
cat > in.js <<'J'
import * as THREE from 'three';
import { EffectComposer } from 'three/addons/postprocessing/EffectComposer.js';
import { RenderPass } from 'three/addons/postprocessing/RenderPass.js';
import { UnrealBloomPass } from 'three/addons/postprocessing/UnrealBloomPass.js';
import { OutputPass } from 'three/addons/postprocessing/OutputPass.js';
import { RoomEnvironment } from 'three/addons/environments/RoomEnvironment.js';
import { RoundedBoxGeometry } from 'three/addons/geometries/RoundedBoxGeometry.js';
window.LF3 = { THREE, EffectComposer, RenderPass, UnrealBloomPass, OutputPass, RoomEnvironment, RoundedBoxGeometry };
J
mkdir -p "$(dirname "$OUT")"
npx esbuild in.js --bundle --minify --format=iife --legal-comments=inline --banner:js="/* three $VER, MIT, https://threejs.org */" --outfile="$OUT" --log-level=warning
echo "lanefall: $(du -h "$OUT" | cut -f1) of three.js"
