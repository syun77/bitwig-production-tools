#!/bin/bash
# SPDX-License-Identifier: GPL-3.0-or-later
set -euo pipefail
cd "$(dirname "$0")/.."
extensions="${1:-}/libs/clap-juce-extensions"
case "${1:-}" in
    prism) name="Prism XT"; id=local.bitwigproductiontools.prismxt; build="prism xt/build"
           target=surge-xt; root="$build/src/surge-xt"
           extensions="prism xt/surge/libs/clap-juce-extensions"
           export CLAP_PLUCK="PX FX Pluck" ;;
    morph) export CLAP_PLUCK="MORPH Pluck"; name=MORPH; id=audio.phaz6.morph; build=morph/build; target=MORPH; root="$build"
           extensions=morph/upstream/modules/clap-juce-extensions
           export CLAP_CHECK_CONTROLS="$PWD/morph/controls.txt" ;;
    phaz6) export CLAP_PLUCK="PHAZ6 Pluck"; name=PHAZ6; id=audio.phaz6.synth; build=phaz6/build; target=PHAZ6; root="$build/source" ;;
    dens8) name=DENS8; id=audio.phaz6.dens8; build=dens8/ignore/dens8; target=OB-Xf; root="$build" ;;
    *) echo "Usage: $0 phaz6|dens8|morph|prism" >&2; exit 2 ;;
esac

targets="$build/CMakeFiles/TargetDirectories.txt"
grep -Fq "/${target}_CLAP.dir" "$targets"
excluded='VST3?|AU|AUv3|Standalone|LV2|AAX'
# Surge configures unused AU and Standalone targets. build.sh builds only CLAP.
if [[ $target == surge-xt ]]; then excluded='VST3?|LV2|AAX'; fi
if grep -E "/${target}_(${excluded})\.dir$" "$targets"; then
    echo "Unexpected plug-in target" >&2
    exit 1
fi
bundle="$PWD/$root/${target}_artefacts/Release/CLAP/$name.clap"
codesign --verify --strict "$bundle"
if [[ $name == DENS8 ]]; then
    diff -qr "dens8/assets/installer/Surge Synth Team/OB-Xf/Patches" "$bundle/Contents/Resources/DENS8/Patches"
fi

host="$PWD/$build/clap-test"
mkdir -p "$host/home"
clang++ -std=c++17 -I"$extensions/clap-libs/clap/include" common/clap-smoke.cpp -o "$host/check"
HOME="$host/home" CFFIXED_USER_HOME="$host/home" DENS8_DOCUMENT_FOLDER="$host/home" \
    "$host/check" "$bundle" "$name" "$id"
