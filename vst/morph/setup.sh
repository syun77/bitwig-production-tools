#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
revision=841805a1e28a001f7531c777086463697ad4fd8e
if [[ ! -e upstream ]]; then
    git init -q upstream
    git -C upstream remote add origin https://github.com/FigBug/Wavetable.git
fi
cd upstream
if ! git rev-parse --verify HEAD >/dev/null 2>&1; then
    git fetch --depth 1 origin "$revision"
    git checkout --detach "$revision"
fi
[[ "$(git rev-parse HEAD)" == "$revision" ]] || { echo "Expected Wavetable $revision" >&2; exit 1; }
git submodule update --init --depth 1 --jobs 5 modules/{MTS-ESP,clap-juce-extensions,gin,juce,melatonin_inspector}
git submodule update --init --recursive --depth 1 --jobs 4 modules/clap-juce-extensions
