#!/usr/bin/env bash
# Fetches models the full editions use, at build time (they are binaries, so they are never committed):
# - MediaPipe Hand Landmarker (Apache-2.0), for camera-assisted Echo calibration.
# - Cactus Needle's engine, via fetch-needle.sh.
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p app/src/vision/assets
# It comes inside the gesture recognizer below, so a copy from an older build is removed.
rm -f app/src/vision/assets/hand_landmarker.task
# - MediaPipe Gesture Recognizer (Apache-2.0): hand signs for Air control; it carries its own hand landmarker.
g=app/src/vision/assets/gesture_recognizer.task
[ -s "$g" ] || curl -fsSL "https://storage.googleapis.com/mediapipe-models/gesture_recognizer/gesture_recognizer/float16/latest/gesture_recognizer.task" -o "$g"
echo "gesture model: $(du -h "$g" | cut -f1)"
# - MediaPipe Face Landmarker (Apache-2.0), with blendshapes: face expressions (eyebrows, smile, wink...) for Air control.
fm=app/src/vision/assets/face_landmarker.task
[ -s "$fm" ] || curl -fsSL "https://storage.googleapis.com/mediapipe-models/face_landmarker/face_landmarker/float16/latest/face_landmarker.task" -o "$fm"
echo "face model: $(du -h "$fm" | cut -f1)"
# - MediaPipe Pose Landmarker, lite (Apache-2.0): whole-body tracking for Playground's AR effects.
pm=app/src/vision/assets/pose_landmarker_lite.task
[ -s "$pm" ] || curl -fsSL "https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_lite/float16/latest/pose_landmarker_lite.task" -o "$pm"
echo "pose model: $(du -h "$pm" | cut -f1)"
# - MediaPipe Object Detector, EfficientDet-Lite0 int8 (Apache-2.0): household things for Room scan, and cars, bikes and
#   people for Drive's road watch (both full editions).
od=app/src/vision/assets/efficientdet_lite0.tflite
[ -s "$od" ] || curl -fsSL "https://storage.googleapis.com/mediapipe-models/object_detector/efficientdet_lite0/int8/1/efficientdet_lite0.tflite" -o "$od"
echo "object model: $(du -h "$od" | cut -f1)"
# - MediaPipe Magic Touch (Apache-2.0): the thing you touch in a photo, for Cut out and erase.
mt=app/src/vision/assets/magic_touch.tflite
[ -s "$mt" ] || curl -fsSL "https://storage.googleapis.com/mediapipe-models/interactive_segmenter/magic_touch/float32/1/magic_touch.tflite" -o "$mt"
echo "e24338a717c1b7ad8d159666677ef400babb7f33b8ad60c4d96db4ecf694cd25  $mt" | sha256sum -c --quiet -
./scripts/fetch-needle.sh

# Road signs (Ultimate+): PP-OCRv3's text finder and reader (Apache-2.0, PaddlePaddle), as packed for ONNX Runtime by RapidOCR.
sg=app/src/ultimateplus/assets/signs
if [ ! -s "$sg/find.onnx" ] || [ ! -s "$sg/read.onnx" ]; then
  mkdir -p "$sg"; w=$(mktemp -d)
  curl -fsSL "https://files.pythonhosted.org/packages/b7/ef/0df9a58310895ab357f85df67935af6a8fb98f0965c7476cee6fcb966a7e/rapidocr_onnxruntime-1.2.3-py3-none-any.whl" -o "$w/r.whl"
  echo "c707d3a6eb72d13119afe9602d3cc36d8b2a4a4d74e9575cf1b0e67ed6a27819  $w/r.whl" | sha256sum -c --quiet -
  unzip -p "$w/r.whl" rapidocr_onnxruntime/models/ch_PP-OCRv3_det_infer.onnx > "$sg/find.onnx"
  unzip -p "$w/r.whl" rapidocr_onnxruntime/models/ch_PP-OCRv3_rec_infer.onnx > "$sg/read.onnx"
  rm -r "$w"
fi
