#!/bin/bash
# Runs the Forge 1.5.2 release jar the way players do: a dedicated server and a client, each a vanilla 1.5.2 jar
# with the Forge universal zip merged in, the mod in mods/, FML libraries from a mirror (FML's own host is gone).
# Needs a previous Voldeloom build of backends/forge-1.5.2 (vanilla jars and natives in its cache) and the release
# jar built with -PkeepDevShot, so the client joins the server and checks itself.
#
#   tools/forge152-install-test.sh <release jar> <work dir>
#
# Logs: <work dir>/server/out.log, <work dir>/client/client.log; screenshots in <work dir>/client/home/.minecraft.
set -u
TOOLS=$(dirname "$(readlink -f "$0")")
JAR=$(readlink -f "$1")
W=$(readlink -m "$2")
JAVA8=${JAVA8:-java}
MIRROR=${MIRROR:-https://files.prismlauncher.org/fmllibs/%s}
GRADLE_CACHE=${GRADLE_USER_HOME:-$HOME/.gradle}/caches
VOLDELOOM=$GRADLE_CACHE/voldeloom
MODULES=$GRADLE_CACHE/modules-2/files-2.1
FORGE=$(ls "$MODULES"/net.minecraftforge/forge/1.5.2-7.8.1.738/*/forge-1.5.2-7.8.1.738-universal.zip | head -1)

rm -rf "$W"
mkdir -p "$W/server/mods" "$W/client/home/.minecraft/mods" "$W/client/natives"

# A jar mod install: vanilla classes, Forge on top, no signature.
merge() {
    local out=$1 vanilla=$2 tmp
    tmp=$(mktemp -d)
    (cd "$tmp" && unzip -q -o "$vanilla" && unzip -q -o "$FORGE" && rm -rf META-INF && zip -q -r "$out" .)
    rm -rf "$tmp"
}
merge "$W/server/minecraft_server.jar" "$(ls "$VOLDELOOM"/minecraft-1.5.2-server-*.jar | grep -v etag | head -1)"
merge "$W/client/minecraft.jar" "$(ls "$VOLDELOOM"/minecraft-1.5.2-client-*.jar | grep -v etag | head -1)"
cp "$JAR" "$W/server/mods/"
cp "$JAR" "$W/client/home/.minecraft/mods/"
cp $(find "$VOLDELOOM/natives" -path '*/1.5.2-*' -name '*.so') "$W/client/natives/"
printf "online-mode=false\ngamemode=1\n" > "$W/server/server.properties"
echo "dev" > "$W/server/ops.txt"
echo "6000 join 127.0.0.1:25565" > "$W/client/home/.minecraft/overflight-autoshot"

# The server reads its console from a fifo kept open on fd 3.
mkfifo "$W/server/in"
(cd "$W/server" && cat in | timeout 900 "$JAVA8" -Xmx512m -Doverflight.test="$W" -Dfml.core.libraries.mirror="$MIRROR" \
    -cp minecraft_server.jar net.minecraft.server.MinecraftServer nogui > out.log 2>&1) &
exec 3>"$W/server/in"
for _ in $(seq 1 120); do
    grep -q "Done (" "$W/server/out.log" 2>/dev/null && break
    sleep 2
done
failed=0
python3 "$TOOLS/airspace_run_legacy_test.py" "$W/server/in" "$W/server/out.log" || failed=1
# Issued before the client joins, so it has to reach it as a replay.
echo "airspace spawn airliner_widebody 350" >&3
sleep 2
# The spawn point is often inside a tree; once the client is in, lift it straight up, clear of the trees but over the
# same (already generated) chunks. It flies, so it stays up.
(for _ in $(seq 1 240); do
    at=$(grep -o "Dev\[[^]]*\] logged in with entity id [0-9]* at ([-0-9.]*, [-0-9.]*, [-0-9.]*)" "$W/server/out.log" \
        | sed 's/.*at (\([-0-9.]*\), [-0-9.]*, \([-0-9.]*\))/\1 \2/')
    if [ -n "$at" ]; then
        set -- $at
        sleep 1
        echo "tp Dev $1 100 $2" >&3
        break
    fi
    sleep 0.5
done) &

CP="$W/client/minecraft.jar"
for lib in org.lwjgl.lwjgl/lwjgl/2.9.0 org.lwjgl.lwjgl/lwjgl_util/2.9.0 net.java.jinput/jinput/2.0.5 net.java.jutils/jutils/1.0.0; do
    CP="$CP:$(ls "$MODULES"/$lib/*/*.jar | grep -v sources | head -1)"
done
(cd "$W/client" && LIBGL_ALWAYS_SOFTWARE=1 timeout 400 xvfb-run -a -s "-screen 0 1280x720x24 +extension RANDR" \
    "$JAVA8" -Xmx768m -Doverflight.test="$W" -Duser.home="$W/client/home" -Djava.library.path="$W/client/natives" \
    -Dfml.core.libraries.mirror="$MIRROR" -cp "$CP" net.minecraft.client.Minecraft Dev - > client.log 2>&1)
echo "client exited with $?"
# What the player ordered with their convoy still runs, though they have left.
for _ in $(seq 1 90); do
    grep -qF "[Dev] the convoy is overhead" "$W/server/out.log" && break
    sleep 1
done
grep -F "[Dev] the convoy is overhead" "$W/server/out.log" || { echo "the player's command never ran" >&2; failed=1; }
echo "stop" >&3
sleep 10
exec 3>&-
pkill -f "overflight.test=$W" || true
exit "$failed"
