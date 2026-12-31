#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
cmake --build build --target phaz6_editor_test --parallel "${JOBS:-6}"
cd build
mkdir -p PHAZ6
./editor-test/bin/host/phaz6_editor_test
