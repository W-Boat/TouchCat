#!/usr/bin/env bash
set -euo pipefail
apk=$1
tools="$ANDROID_HOME/build-tools/36.0.0"
"$tools/apksigner" verify --verbose "$apk"
"$tools/zipalign" -c -P 16 4 "$apk"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
unzip -q "$apk" 'lib/*/*.so' -d "$tmp"
for abi in arm64-v8a x86_64; do
    test -s "$tmp/lib/$abi/libtouchcat.so"
done
for lib in "$tmp"/lib/*/*.so; do
    echo "Checking 16 KiB ELF alignment for ${lib#"$tmp"/}"
    readelf -W -l "$lib" | python3 -c 'import sys
alignments = [int(line.split()[-1], 0) for line in sys.stdin if line.lstrip().startswith("LOAD")]
assert alignments and min(alignments) >= 16384, alignments'
done
