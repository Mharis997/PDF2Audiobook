#!/usr/bin/env bash
# Downloads the Kokoro int8 multi-lang v1.0 model (sherpa-onnx build) into the voicepack asset pack.
# Source: huggingface.co/csukuangfj/kokoro-int8-multi-lang-v1_0 (sherpa-onnx author), pinned to one commit.
# Needs: bash, curl, python3, sha256sum (or shasum).
set -euo pipefail
REPO="csukuangfj/kokoro-int8-multi-lang-v1_0"
REV="57adb37fc0e8d4bd430cfc1b8f8c2294945b9af2"
DEST="$(cd "$(dirname "$0")/.." && pwd)/android/voicepack/src/main/assets/kokoro"
# Unused by the app: British-English lexicon (US lexicon + espeak cover it) and dict/ (ignored since sherpa-onnx 1.12.15).
SKIP_RE='^(\.gitattributes|README\.md|lexicon-gb-en\.txt|dict/.*)$'

sha() { if command -v sha256sum >/dev/null; then sha256sum "$1" | cut -d' ' -f1; else shasum -a 256 "$1" | cut -d' ' -f1; fi; }

mkdir -p "$DEST"
# One "path<TAB>url-encoded-path" line per file (espeak data has names like "!v/Mr").
curl -fsS "https://huggingface.co/api/models/$REPO/tree/$REV?recursive=true" |
  python3 -c 'import json,sys,urllib.parse as u; [print(f["path"]+"\t"+u.quote(f["path"])) for f in json.load(sys.stdin) if f["type"]=="file"]' |
while IFS=$'\t' read -r f enc; do
  [[ "$f" =~ $SKIP_RE ]] && continue
  out="$DEST/$f"
  [[ -s "$out" ]] && continue
  mkdir -p "$(dirname "$out")"
  ok=0
  for i in 1 2 3 4; do
    if curl -fsSL -o "$out.part" "https://huggingface.co/$REPO/resolve/$REV/$enc"; then ok=1; break; fi
    echo "retry $i: $f" >&2; sleep $((i * 5))
  done
  [[ $ok == 1 ]] || { echo "Download failed: $f" >&2; exit 1; }
  mv "$out.part" "$out"
done

check() { [[ "$(sha "$DEST/$1")" == "$2" ]] || { echo "SHA-256 mismatch: $1" >&2; exit 1; }; }
check model.int8.onnx  "75635ea3b85a32d00094dcdd61a258aba87c160f7c264c304a7b3ae9d734195e"
check voices.bin       "1c5a5b983d3d50d8586d437a51f3faa2da7919ce76a013c081e65671a3447c29"
echo "Voice pack ready: $(du -sh "$DEST" | cut -f1) in $DEST"
