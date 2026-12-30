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
follow-eyes.onnx 57fe1a2b3d500813fe4987c4209b856920f187ab0b7723d81586b607ea2cffc1 jax-image-tools/edgetam-video-onnx/resolve/8ca3d3e4169938e65b552cdf14542fde25e8badb/vision_encoder.onnx
follow-hand.onnx ee24ee1cae6ecc71889912c1893e08b09f645bb63875108ccd180f7218a3647d jax-image-tools/edgetam-video-onnx/resolve/8ca3d3e4169938e65b552cdf14542fde25e8badb/mask_decoder.onnx
follow-recall.onnx 6477d775639905945949508c08a2c652d01e5933c0eb00a02225ae5f6aa1602c jax-image-tools/edgetam-video-onnx/resolve/8ca3d3e4169938e65b552cdf14542fde25e8badb/memory_attention.onnx
follow-store.onnx 035b30f8fb1f7c99211ada6eb9d72f0819de819ef94310b14e8147dc97f120ec jax-image-tools/edgetam-video-onnx/resolve/8ca3d3e4169938e65b552cdf14542fde25e8badb/memory_encoder.onnx
faces.onnx 8f2383e4dd3cfbb4553ea8718107fc0423210dc964f9f4280604804ed2552fa4 opencv/face_detection_yunet/resolve/3cc26e7f1014a5ee5d74a42acee58bafc9d0a310/face_detection_yunet_2023mar.onnx
lines.onnx ee40e80071ba3a320d4efda75f3e22047a7d049e9bf7bcaaf9daea23fc21b935 monkt/paddleocr-onnx/resolve/7b02d0a30a07ba2b92ad1ff5a8941ae2c633de65/detection/v3/det.onnx
letters.onnx 4e16deb22c4da6468bdca539b2cd3c8687825538b67109177c47d359ab994cd7 monkt/paddleocr-onnx/resolve/7b02d0a30a07ba2b92ad1ff5a8941ae2c633de65/languages/english/rec.onnx
between.onnx 702802d0862ab78f2d72133c6bc3768e7e89b81756f7cd51d1055a2fe3d06577 t9749/rife-4.25-lite-onnx/resolve/8d1488a82e19fd2f2ca5b3ee1d1bfacd6787b9df/rife_v425lite.onnx
parts.onnx 26027c926d6f7043875dd0c0d41bf0220857121680a9b4c1c3a09fe7f6b17113 Healthykid/scnet-small-onnx/resolve/8b5c0b04596657ea37474640c688c87b47ab1af7/scnet_small_T476_f16w.onnx
LIST
# The voice needs a small change to sound right in the app's runtime (python3 with onnx).
if ! have voice.onnx 7bae3a7588677e2de86967e6ada29501214e341664a5fb881f7f723f89f9353c; then
  raw="$(mktemp)"; trap 'rm -f "$raw"' EXIT
  echo "Fetching voice.onnx"
  curl -fsSL --retry 4 --retry-delay 2 "https://huggingface.co/KittenML/kitten-tts-nano-0.2/resolve/9c81564aa56c6fb79f83780e87099357b88d6617/kitten_tts_nano_v0_2.onnx" -o "$raw"
  have "$raw" 42fa8809db319cd7c4c83b3c501e2313bf90edf610235291cad605e4adcb242d || { echo "voice.onnx is not the file it should be" >&2; exit 1; }
  python3 ../../../tools/voice.py "$raw" voice.onnx
fi
# These two come packed.
while read -r name sum from; do
  have "$name" "$sum" && continue
  echo "Fetching $name"
  curl -fsSL --retry 4 --retry-delay 2 "https://huggingface.co/TelegramMessenger/TinyASR/resolve/0b8ad96c026b90e3d47e20fa2b3d7b0c87a68239/models/$from" | gzip -d > "$name.new"
  have "$name.new" "$sum" || { rm -f "$name.new"; echo "$name is not the file it should be" >&2; exit 1; }
  mv "$name.new" "$name"
done <<'LIST'
ears.bin 93d31b5893148bc52012611ad0075fd84d1b51eee5b32bac8fca39fa1c8afdf3 en-es-it-pt.tzf.gz
speaking.onnx f6f4407b41e05e277e7f5cfd9b9ae957b1dfe763c6076a934734c0b448e09b31 silero_vad.onnx.gz
LIST
