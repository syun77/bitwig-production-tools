#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
case "${1:-CLAP}" in
    CLAP|clap) ;;
    *) echo "Usage: ./build.sh [CLAP]" >&2; exit 2 ;;
esac
unset VST2SDK_DIR
cmake -S surge -B build -DCMAKE_BUILD_TYPE=Release -DCMAKE_POLICY_VERSION_MINIMUM=3.5 \
    -DSURGE_SKIP_VST3=ON -DSURGE_SKIP_WERROR=ON -DSURGE_BUILD_FX=ON -DSURGE_BUILD_TESTRUNNER=OFF -DSURGE_SKIP_STANDALONE=OFF \
    -DSURGE_COPY_AFTER_BUILD=OFF -DSURGE_COPY_TO_PRODUCTS=OFF
cmake --build build --target surge-xt_CLAP --parallel "${JOBS:-6}"

bundle="build/src/surge-xt/surge-xt_artefacts/Release/CLAP/Prism XT.clap"
test -s "$bundle/Contents/MacOS/Prism XT"
codesign --force --sign - "$bundle"
codesign --verify --strict "$bundle"
