#!/usr/bin/env bash
set -euo pipefail

screenshots=$1
log=$2
shift 2

mkdir -p "$screenshots"
# Minecraft picks a new filename for every shot; files from earlier runs
# cannot satisfy this one, even on a filesystem with coarse timestamps.
shopt -s globstar nullglob dotglob
declare -A existing=()
for png in "$screenshots"/**/*.png; do
    existing["$png"]=1
done

"$@" 2>&1 | tee "$log"
grep -qF "Autoshot 3-horizon-with-sky" "$log"
for png in "$screenshots"/**/*.png; do
    if [[ -f "$png" && ! -L "$png" && -s "$png" && ! ${existing["$png"]+present} ]]; then
        exit 0
    fi
done
echo "Client smoke test produced no new screenshot" >&2
exit 1
