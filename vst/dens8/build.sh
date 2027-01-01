#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
revision=598d372983d97c372123e60842346015eb87af8e
build=ignore/dens8
mkdir -p ignore
if [[ ! -f ignore/dependencies-$revision ]]; then
    upstream=${OBXF_SOURCE:-ignore/upstream}
    if [[ ! -d "$upstream/.git" ]]; then
        git init "$upstream"
        git -C "$upstream" remote add origin https://github.com/surge-synthesizer/OB-Xf.git
        git -C "$upstream" fetch --depth 1 origin "$revision"
        git -C "$upstream" checkout --detach "$revision"
    fi
    [[ $(git -C "$upstream" rev-parse HEAD) == "$revision" ]]
    git -C "$upstream" submodule update --init --recursive --depth 1 --jobs 6
    git -C "$upstream" config -f .gitmodules --get-regexp '\.path$' |
    while read -r key path; do
        mkdir -p "$path"
        rsync -a --exclude=.git "$upstream/$path/" "$path/"
    done
    touch "ignore/dependencies-$revision"
fi
printf 'SST_VERSION_INFO\n%.7s\n-no-tag-\nmain\nLocal-%.7s\n' "$revision" "$revision" > BUILD_VERSION
cmake -S . -B "$build" -DCMAKE_BUILD_TYPE=Release -DOBXF_BUILD_TESTS=ON -DCOPY_PLUGIN_AFTER_BUILD=OFF
cmake --build "$build" --parallel "${JOBS:-6}" --target OB-Xf_VST3 OB-Xf_CLAP obxf-tests
release="$build/OB-Xf_artefacts/Release"
bundles=("$release/VST3/DENS8.vst3" "$release/CLAP/DENS8.clap")
if [[ "$(uname)" == Darwin ]]; then
    for bundle in "${bundles[@]}"; do
        codesign --force --sign - "$bundle"
        codesign --verify --strict "$bundle"
    done
fi
DENS8_DOCUMENT_FOLDER="$PWD/$build/test-data" "$build/src/tests/obxf-tests_artefacts/Release/obxf-tests"
for bundle in "${bundles[@]}"; do
    echo "$PWD/$bundle"
done
