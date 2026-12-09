#!/usr/bin/env bash
set -euo pipefail

screenshots=$1
log=$2
shift 2

mkdir -p "$screenshots"
started=$(mktemp)
trap 'rm -f -- "$started"' EXIT
"$@" 2>&1 | tee "$log"
grep -qF "Autoshot 3-horizon-with-sky" "$log"
if [[ -z $(find "$screenshots" -type f -name '*.png' -size +0c -newer "$started" -print -quit) ]]; then
    echo "Client smoke test produced no new screenshot" >&2
    exit 1
fi
