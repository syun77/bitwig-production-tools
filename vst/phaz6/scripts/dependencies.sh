#!/bin/bash
# Only external libraries live in these checkouts. Never reset local edits.
set -euo pipefail
cd "$(dirname "$0")/../libs"
while read -r name revision url; do
    if [[ ! -d "$name" ]]; then
        git init -q "$name"
        git -C "$name" remote add origin "$url"
    fi
    if [[ ! -d "$name/.git" ]]; then
        echo "Expected an independent Git checkout at libs/$name" >&2
        exit 1
    fi
    if ! git -C "$name" rev-parse --verify HEAD >/dev/null 2>&1; then
        git -C "$name" fetch --depth=1 origin "$revision"
        git -C "$name" checkout -q --detach "$revision"
    fi
    if [[ "$(git -C "$name" rev-parse HEAD)" != "$revision" ]]; then
        echo "Unexpected revision in libs/$name. Move it aside and retry." >&2
        exit 1
    fi
    if [[ -f "$name/.gitmodules" ]]; then
        git -C "$name" submodule update --init --recursive --depth 1
    fi
done < dependencies.lock
