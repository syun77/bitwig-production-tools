#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
./scripts/dependencies.sh
cmake -S . -B build -DCMAKE_BUILD_TYPE=Release
cmake --build build --target PHAZ6_VST3 --parallel "${JOBS:-6}"
bundle=build/source/PHAZ6_artefacts/Release/VST3/PHAZ6.vst3
if [[ "$(uname)" == Darwin ]]; then
    # JUCE generates moduleinfo.json after its signing step. Seal the final bundle.
    codesign --force --sign - "$bundle"
    codesign --verify --strict "$bundle"
fi
echo "$PWD/$bundle"
