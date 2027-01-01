#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
./scripts/dependencies.sh
cmake -S . -B build -DCMAKE_BUILD_TYPE=Release
cmake --build build --target PHAZ6_CLAP --parallel "${JOBS:-6}"
release="build/source/PHAZ6_artefacts/Release"
bundle="$release/CLAP/PHAZ6.clap"
if [[ "$(uname)" == Darwin ]]; then
    codesign --force --sign - "$bundle"
    codesign --verify --strict "$bundle"
fi
echo "$PWD/$bundle"
