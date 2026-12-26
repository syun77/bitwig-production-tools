#!/bin/bash
set -eu
cd "$(dirname "$0")"
./swift-local build -c release
if [[ -n "${VST3_SDK:-}" || -n "${CLAP_INCLUDE:-}" ]]; then
  bash Tools/build-voice-probe.sh
fi
swiftc -O -module-cache-path .build/modules Sources/Companion/{Voicing,VoiceCache}.swift \
  Tools/VoiceIndex.swift -o ".build/VoiceIndex.$$"
mv ".build/VoiceIndex.$$" .build/VoiceIndex
app="${COMPANION_APP_PATH:-dist/X-TOUCH MINI Companion.app}"
mkdir -p "$app/Contents/MacOS"
cp .build/release/Companion "$app/Contents/MacOS/"
if [[ -x .build/VoiceProbe ]]; then
  cp .build/VoiceProbe "$app/Contents/MacOS/"
  codesign --force --sign - "$app/Contents/MacOS/VoiceProbe"
fi
cp Info.plist "$app/Contents/"
codesign --force --sign - "$app"
codesign --verify --strict "$app"
