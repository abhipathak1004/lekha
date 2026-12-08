#!/bin/sh
# Development only: copy the Whisper turbo model into the debug app on a phone
# connected by USB, and verify it. Importing from inside the app comes later.
#
#   tools/push_model.sh path/to/sherpa-onnx-whisper-turbo
set -eu

source_dir=${1:?usage: tools/push_model.sh path/to/sherpa-onnx-whisper-turbo}
adb=${ADB:-adb}
package=in.lekha.android
staging=/data/local/tmp/lekha-model
target=files/models/whisper-turbo
files="turbo-encoder.int8.onnx turbo-decoder.int8.onnx turbo-tokens.txt"

for f in $files; do
  [ -f "$source_dir/$f" ] || { echo "missing $source_dir/$f" >&2; exit 1; }
done

trap '"$adb" shell rm -rf "$staging"' EXIT
"$adb" shell mkdir -p "$staging"
"$adb" shell run-as "$package" mkdir -p "$target"
for f in $files; do
  echo "copying $f"
  "$adb" push "$source_dir/$f" "$staging/$f" >/dev/null
  "$adb" shell run-as "$package" cp "$staging/$f" "$target/$f"
  "$adb" shell rm "$staging/$f"
  here=$(shasum -a 256 "$source_dir/$f" | cut -d' ' -f1)
  there=$("$adb" shell run-as "$package" sha256sum "$target/$f" | cut -d' ' -f1)
  [ "$here" = "$there" ] || { echo "checksum mismatch for $f" >&2; exit 1; }
done
echo "model installed and verified"
