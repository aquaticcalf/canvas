#!/bin/bash
# Fetches the bigger models once and puts them into app/assets/models. The app itself never downloads anything.
# usage: tools/models.sh
set -euo pipefail
cd "$(dirname "$0")/../app/assets/models"
have() { echo "$2  $1" | sha256sum -c - >/dev/null 2>&1; }
while read -r name sum from; do
  [ -n "$name" ] || continue
  have "$name" "$sum" && continue
  echo "Fetching $name"
  curl -fsSL --retry 4 --retry-delay 2 "https://huggingface.co/$from" -o "$name.new"
  have "$name.new" "$sum" || { rm -f "$name.new"; echo "$name is not the file it should be" >&2; exit 1; }
  mv "$name.new" "$name"
done <<'LIST'
eraser.onnx 4e3b78a253eb4abf21896811c928ffa91214b916e5d6ced24cecdd7999b4aaa1 othytenk/lama-int4-int8/resolve/b52ebb642126086fe3da1524a3b1d7629ae4c6a9/lama_int4_int8_r4.onnx
clean.onnx e1157049059434ae0d5857e32c812abea227b975e946b2eb64d001abbce156d3 soniqo/DeepFilterNet3-ONNX/resolve/63d8ba442ba900143c468b798e94a04009b2f0c9/deepfilter.onnx
sharpen.onnx 1940a93ee08283a0a7286183186357b1688fe9fa8ede74604b424586aaddf112 CoderViking/realesr-general-x4v3-onnx/resolve/c6a971706797c7502945a2b4c4274fce4900d4ab/realesr-general-x4v3.onnx
depth.onnx eca72971aea64216d767c70c534160de53b5435b588d362bac6dbd5a73f9bf1e onnx-community/depth-anything-v2-small/resolve/4472b7362082ad9968fee890ca0f1e5aca36b93d/onnx/model_q4f16.onnx
ears.bin c77c5766f1cef09b6b7d47f21b546cbddd4157886b3b5d6d4f709e91e66c7c2b ggerganov/whisper.cpp/resolve/5359861c739e955e79d9a303bcbc70fb988958b1/ggml-tiny.en-q5_1.bin
follow-eyes.onnx 57fe1a2b3d500813fe4987c4209b856920f187ab0b7723d81586b607ea2cffc1 jax-image-tools/edgetam-video-onnx/resolve/8ca3d3e4169938e65b552cdf14542fde25e8badb/vision_encoder.onnx
follow-hand.onnx ee24ee1cae6ecc71889912c1893e08b09f645bb63875108ccd180f7218a3647d jax-image-tools/edgetam-video-onnx/resolve/8ca3d3e4169938e65b552cdf14542fde25e8badb/mask_decoder.onnx
follow-recall.onnx 6477d775639905945949508c08a2c652d01e5933c0eb00a02225ae5f6aa1602c jax-image-tools/edgetam-video-onnx/resolve/8ca3d3e4169938e65b552cdf14542fde25e8badb/memory_attention.onnx
follow-store.onnx 035b30f8fb1f7c99211ada6eb9d72f0819de819ef94310b14e8147dc97f120ec jax-image-tools/edgetam-video-onnx/resolve/8ca3d3e4169938e65b552cdf14542fde25e8badb/memory_encoder.onnx
LIST
