#!/usr/bin/env bash
# The screenshot run must not continue if the server clock is still ticking.
set -euo pipefail

if [[ $# != 3 ]]; then
    echo "Expected RCON port, password and daylight rule" >&2
    exit 2
fi
case "$3" in
    doDaylightCycle|advance_time) ;;
    *) echo "Unknown daylight rule: $3" >&2; exit 2 ;;
esac

reply=$(python3 "$(dirname "$0")/rcon.py" "$1" "$2" "gamerule $3 false")
printf '%s\n' "$reply"
# Both spellings occur in the supported Minecraft versions.
if ! grep -Eq "^Game ?rule $3 is now set to:? false[[:space:]]*$" <<< "$reply"; then
    echo "The server did not confirm that daylight is stopped" >&2
    exit 1
fi
