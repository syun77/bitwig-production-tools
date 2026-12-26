#!/bin/bash
set -eu
cd "$(dirname "$0")/.."
: "${VST3_SDK:?Set VST3_SDK to the VST3 SDK root}"
: "${CLAP_INCLUDE:?Set CLAP_INCLUDE to the directory containing clap/clap.h}"
mkdir -p .build
clang++ -std=c++17 -O2 -fobjc-arc -DRELEASE=1 -I"$VST3_SDK" -I"$CLAP_INCLUDE" \
  Tools/VoiceProbe.mm \
  "$VST3_SDK"/public.sdk/source/{common/{memorystream,commonstringconvert},vst/{hosting/{hostclasses,pluginterfacesupport},utility/stringconvert,vstinitiids}}.cpp \
  "$VST3_SDK"/pluginterfaces/base/{coreiids,funknown,ustring}.cpp \
  -lz -framework Cocoa -o ".build/VoiceProbe.$$"
mv ".build/VoiceProbe.$$" .build/VoiceProbe
