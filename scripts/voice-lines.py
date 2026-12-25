#!/usr/bin/env python3
"""Records what the helper says most, in every voice, into app/src/speech/assets/voice/lines.pack (+ lines.json).

Needs: Kokoro 82M's model_quantized.onnx (Apache 2.0) and its voices as raw float32 files, `pip install onnxruntime numpy`, ffmpeg with libopus, and the
sounds of each line on stdin as "line<TAB>sounds" (from SpeechSounds, so a recording and the phone say a word the same way).
Usage: voice-lines.py MODEL VOICES_DIR < sounds.tsv
"""
import json, subprocess, sys, numpy as np, onnxruntime as ort, re, pathlib
root = pathlib.Path(__file__).resolve().parent.parent; out = root / "app/src/speech/assets/voice"
kt = (root / "app/src/main/java/app/ultimate/voice/say/Sounds.kt").read_text()
vocab = {p[0]: int(p[1:]) for p in re.search(r'\(";1 (.+?)"\.split', kt).group(1).split(" ")} | {";": 1, " ": 16}
voices = {v["id"]: v for v in json.loads((out / "voices.json").read_text())}
s = ort.InferenceSession(sys.argv[1]); load = lambda n: np.fromfile(f"{sys.argv[2]}/{n}.bin", np.float32).reshape(-1, 256)
lines = [l.rstrip("\n").split("\t") for l in sys.stdin if "\t" in l]; pack = bytearray(); index = {"lines": [l for l, _ in lines]}
for id, v in voices.items():
    style = np.mean([load(n) for n in v["from"]], axis=0).astype(np.float32); (out / f"{id}.voice").write_bytes(style[:300].astype("<f2").tobytes()); at = []
    for line, snd in lines:
        ids = [vocab[c] for c in snd if c in vocab]; a = s.run(None, {"input_ids": np.array([[0, *ids, 0]], np.int64), "style": style[len(ids)][None], "speed": np.array([v["speed"]], np.float32)})[0].reshape(-1)
        e = np.flatnonzero(abs(a) > .008); a = a[max(0, e[0] - 300):e[-1] + 1500]; a = a * min(.12 / np.sqrt(np.mean(a[abs(a) > .02] ** 2)), .95 / abs(a).max())
        b = subprocess.run(["ffmpeg", "-v", "error", "-f", "f32le", "-ar", str(int(24000 * v["pitch"])), "-ac", "1", "-i", "-", "-ar", "48000", "-c:a", "libopus", "-b:a", "28k", "-application", "voip", "-f", "ogg", "-"], input=a.astype(np.float32).tobytes(), capture_output=True, check=True).stdout
        at.append([len(pack), len(b)]); pack += b
    index[id] = at; print(id, len(pack), flush=True)
(out / "lines.pack").write_bytes(pack); (out / "lines.json").write_text(json.dumps(index, ensure_ascii=False, separators=(",", ":")))
