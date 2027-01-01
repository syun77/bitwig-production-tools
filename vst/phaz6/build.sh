#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
./scripts/dependencies.sh
cmake -S . -B build -DCMAKE_BUILD_TYPE=Release
cmake --build build --target PHAZ6_VST3 PHAZ6_CLAP --parallel "${JOBS:-6}"
release="build/source/PHAZ6_artefacts/Release"
bundles=("$release/VST3/PHAZ6.vst3" "$release/CLAP/PHAZ6.clap")
if [[ "$(uname)" == Darwin ]]; then
    for bundle in "${bundles[@]}"; do
        codesign --force --sign - "$bundle"
        codesign --verify --strict "$bundle"
    done
fi
for bundle in "${bundles[@]}"; do
    echo "$PWD/$bundle"
done
