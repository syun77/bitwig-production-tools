#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
./setup.sh
cmake -S . -B build -DCMAKE_BUILD_TYPE=Release
cmake --build build --target MORPH_CLAP --parallel "${JOBS:-6}"
bundle=build/MORPH_artefacts/Release/CLAP/MORPH.clap
resources="$bundle/Contents/Resources"
mkdir -p "$resources"/{Wavetables,Presets}
cp upstream/LICENSE "$resources/Wavetable-LICENSE.txt"
cp -R upstream/plugin/Resources/WavetablesFLAC/ "$resources/Wavetables/"
find upstream/plugin/Resources/Presets -name '*.xml' -exec cp {} "$resources/Presets/" \;
cp presets/*.xml "$resources/Presets/"
codesign --force --sign - "$bundle"
codesign --verify --strict "$bundle"
echo "$PWD/$bundle"
