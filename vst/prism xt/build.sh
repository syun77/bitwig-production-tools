#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
cmake -S surge -B build -DCMAKE_BUILD_TYPE=Release -DCMAKE_POLICY_VERSION_MINIMUM=3.5 \
    -DSURGE_SKIP_WERROR=ON -DSURGE_BUILD_FX=ON -DSURGE_BUILD_TESTRUNNER=OFF -DSURGE_SKIP_STANDALONE=OFF \
    -DSURGE_COPY_AFTER_BUILD=OFF -DSURGE_COPY_TO_PRODUCTS=OFF
cmake --build build --target surge-xt_VST3 --parallel "${JOBS:-6}"

# JUCE writes moduleinfo.json after its initial signature. Seal the final bundle.
bundle="build/src/surge-xt/surge-xt_artefacts/Release/VST3/Prism XT.vst3"
test -s "$bundle/Contents/Resources/moduleinfo.json"
codesign --force --sign - "$bundle"
codesign --verify --strict "$bundle"
