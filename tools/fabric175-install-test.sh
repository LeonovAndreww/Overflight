#!/bin/bash
# Runs the Legacy Fabric 1.7.5 release jar the way players do: a dedicated server made by the Legacy Fabric installer
# and a client made by portablemc, the mod in mods/ of both. The jar has to be built with -PkeepDevShot, so the client
# joins the server and checks itself.
#
#   tools/fabric175-install-test.sh <jar> <work dir> [world time]
#
# JAVA8 is the Java 8 both run on, INSTALLER_JAVA the one for the installer, PORTABLEMC the launcher; each has a
# default. Needs xvfb-run and port 25565. <work dir>/server is made anew by its installer only if it has none yet.
# Logs: <work dir>/server.log, <work dir>/client.log; screenshots in <work dir>/client/screenshots.
set -euo pipefail

TOOLS=$(dirname "$(readlink -f "$0")")
JAR=$(readlink -f "$1")
W=$(readlink -m "$2")
WORLD_TIME=${3:-6000}
JAVA8=${JAVA8:-java}
INSTALLER_JAVA=${INSTALLER_JAVA:-$JAVA8}
PORTABLEMC=${PORTABLEMC:-portablemc}
LOADER=0.18.3
INSTALLER=1.1.2
INSTALLER_SHA256=622d760e450d81a04925ab5514a1bb9ca4ce56fe2d1ff3b51980e128221eb37f

mkdir -p "$W/server/mods" "$W/client/mods"
if [[ ! -f "$W/server/fabric-server-launch.jar" || ! -f "$W/server/server.jar" ]]; then
    curl -sfL --retry 3 -o "$W/installer.jar" \
        "https://maven.legacyfabric.net/net/legacyfabric/fabric-installer/$INSTALLER/fabric-installer-$INSTALLER.jar"
    echo "$INSTALLER_SHA256  $W/installer.jar" | sha256sum -c --quiet
    # The installer gives up on the first dropped connection.
    for attempt in 1 2 3 4 5; do
        "$INSTALLER_JAVA" -jar "$W/installer.jar" server -dir "$W/server" -mcversion 1.7.5 -loader "$LOADER" \
            -downloadMinecraft && break
        [[ $attempt -lt 5 ]] || exit 1
        sleep $((attempt * 10))
    done
fi
cp "$JAR" "$W/server/mods/overflight.jar"
cp "$JAR" "$W/client/mods/overflight.jar"
echo "eula=true" > "$W/server/eula.txt"
printf 'online-mode=false\nlevel-type=FLAT\ngamemode=1\nenable-command-block=true\nserver-ip=127.0.0.1\nserver-port=25565\n' > "$W/server/server.properties"
echo "remote $WORLD_TIME" > "$W/client/overflight-autoshot"

rm -f "$W/console" "$W/server.log" "$W/client.log"
mkfifo "$W/console"
exec 3<>"$W/console"
(cd "$W/server" && exec timeout 1500 "$JAVA8" -Xmx512M -jar fabric-server-launch.jar nogui <&3 > "$W/server.log" 2>&1) &
SERVER=$!
stop_server() {
    echo stop >&3 || true
    for _ in $(seq 1 30); do kill -0 "$SERVER" 2>/dev/null || return 0; sleep 1; done
    kill "$SERVER" 2>/dev/null || true
}
trap stop_server EXIT

wait_for() { # <pattern> <seconds>
    for _ in $(seq 1 "$2"); do
        if grep -q "$1" "$W/server.log" 2>/dev/null; then return 0; fi
        kill -0 "$SERVER" 2>/dev/null || break
        sleep 1
    done
    echo "The server never said: $1" >&2
    tail -40 "$W/server.log" >&2
    return 1
}

wait_for 'Done (' 300
python3 "$TOOLS/airspace_run_legacy_test.py" "$W/console" "$W/server.log" --blocks "$W/server/world"
echo "time set $WORLD_TIME" >&3
# Nothing of these may reach the client: the sky is cleared, and the other four are mistakes.
echo "airspace spawn airliner_narrowbody 350 90" >&3
echo "airspace clear" >&3
echo "airspace spawn nonsense" >&3
echo "airspace spawn airliner_narrowbody 9000" >&3
echo "airspace spawn airliner_narrowbody 350 NaN" >&3
echo "airspace convoy" >&3
# Before anyone is online: only the replay on login can bring this convoy to the client.
echo "airspace convoy 3 airliner_narrowbody line" >&3
wait_for 'Put a line of 3 airliner_narrowbody over the sky for everyone' 30
# Once the client is in, give it a moment and send a live one.
(
    if wait_for 'joined the game' 900; then
        sleep 3
        echo "airspace spawn airliner_widebody 380 90 smoking" >&3
    fi
) &

LIBGL_ALWAYS_SOFTWARE=1 timeout 900 xvfb-run -a -s "-screen 0 1280x720x24" \
    "$PORTABLEMC" --main-dir "$W/minecraft" start --mc-dir "$W/client" --jvm "$JAVA8" \
    "legacyfabric:1.7.5:$LOADER" > "$W/client.log" 2>&1 || echo "The client exited with $?" >&2

failed=0
expect() { # <file> <text>
    if ! grep -qF -- "$2" "$W/$1"; then echo "Missing in $1: $2" >&2; failed=1; fi
}
expect server.log 'Cleared hand-placed aircraft for everyone'
expect server.log 'No such aircraft type: nonsense'
expect server.log 'The number you have entered (9000) is too big'
expect server.log "'NaN' is not a valid number"
expect server.log '/airspace spawn <type> [flightLevel]'
expect server.log 'Replayed 1 airspace request(s) to'
expect client.log 'Remote join: true'
expect client.log 'Airspace request received: 3 flight(s)'
expect client.log 'Airspace request received: 1 flight(s)'
expect client.log 'Local flights: 3, server flights: 4, manual or server flights listed: 7'
expect client.log "Tab: '/overflight sp' -> '/overflight spawn'"
expect client.log "Tab: '/overfl' -> '/overflight'"
expect client.log "Tab: '/airspace spawn cargo run /weather thun' -> '/airspace spawn cargo run /weather thunder'"
expect client.log 'Sky hook seen: true'
expect client.log 'After leaving: local flights 0, server flights 0'
expect client.log 'Autoshot: done'
if grep -n -i -E 'sky rendering failed|MixinApplyError|MixinTransformerError|InvalidMixin|InjectionError|NoClassDefFoundError|Failed to load entrypoint' \
    "$W/server.log" "$W/client.log"; then
    failed=1
fi
exit "$failed"
