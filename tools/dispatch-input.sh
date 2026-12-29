#!/usr/bin/env bash
set -euo pipefail

if [[ $# != 2 ]]; then
    echo "Expected an input name and value" >&2
    exit 2
fi
case "$1" in
    time) [[ "$2" =~ ^[0-9]{1,9}$ ]] && { printf '%s\n' "$2"; exit 0; } ;;
    weather) case "$2" in clear|rain) printf '%s\n' "$2"; exit 0 ;; esac ;;
    shaderpack) case "$2" in off|true|sildur|bsl|complementary|unbound|solas|bliss|photon) printf '%s\n' "$2"; exit 0 ;; esac ;;
    broken_pack) case "$2" in true|false) printf '%s\n' "$2"; exit 0 ;; esac ;;
esac
echo "Invalid workflow input: $1" >&2
exit 2
