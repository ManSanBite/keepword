#!/usr/bin/env bash
# Puts the public page together in site/: web/, the app's own brain files and the browser runtime.
#   tools/build-site.sh [signed.apk]
set -euo pipefail
cd "$(dirname "$0")/.."
out=site
rm -rf "$out"
mkdir -p "$out/brain" "$out/ort"
cp -r web/. "$out/"
cp brain-lab/engine.js "$out/" # the word rules, the same ones the app uses in Kotlin
for f in model-0.bin model-1.bin vocab.txt judge.json freq.tsv spelling.txt library.json; do
  cp "learning/src/main/assets/brain/$f" "$out/brain/"
done
# the browser runtime for the model (ONNX Runtime, MIT licence), from the npm registry
tmp=$(mktemp -d)
(cd "$tmp" && npm pack --silent onnxruntime-web@1.20.1 >/dev/null && tar xzf onnxruntime-web-*.tgz)
cp "$tmp/package/dist/ort.bundle.min.mjs" "$tmp/package/dist/ort-wasm-simd-threaded.wasm" "$out/ort/"
rm -rf "$tmp"
if [ -n "${1:-}" ]; then cp "$1" "$out/keepword.apk"; fi
touch "$out/.nojekyll"
du -sh "$out"
