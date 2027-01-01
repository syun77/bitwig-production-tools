#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
revision=f7b97c682ade0b87da85ca5968b63d5c7c98e68d
if [[ ! -d surge ]]; then
    git clone --depth 1 --branch release_xt_1.3.4 https://github.com/surge-synthesizer/surge.git surge
fi
if [[ $(git -C surge rev-parse HEAD) != "$revision" ]]; then
    echo "Expected Surge XT 1.3.4 ($revision). Leaving checkout untouched." >&2
    exit 1
fi
git -C surge submodule update --init --recursive --depth 1 --jobs 8
if ! git -C surge apply --reverse --check ../prism.patch 2>/dev/null; then
    git -C surge apply ../prism.patch
fi
if ! git -C surge/libs/JUCE apply --reverse --check ../../../juce-macos.patch 2>/dev/null; then
    git -C surge/libs/JUCE apply ../../../juce-macos.patch
fi
