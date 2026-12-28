#!/bin/bash
# Runs the Forge 1.6.4 or 1.6.3 release jar the way players do: a dedicated server started from the Forge universal jar
# (ServerLaunchWrapper next to the vanilla minecraft_server.<version>.jar and libraries/), and a client started like the
# 1.6 launcher does it (launchwrapper + FMLTweaker over the vanilla client jar), the mod in mods/ of both.
# Needs a previous Voldeloom build of backends/forge-<version> (vanilla jars, Forge and natives in its caches) and the
# release jar built with -PkeepDevShot, so the client joins the server and checks itself. Libraries missing from the
# Gradle cache come from Maven Central and Mojang's library host.
# Java 8 updates with "SHA1 denyAfter 2019-01-01" in jdk.jar.disabledAlgorithms (8u514: jarsigner says "treated as
# unsigned") no longer trust the 2013 client jar's signature, and FML refuses an unsigned jar, so the client gets
# -Dfml.ignoreInvalidMinecraftCertificates=true. Nothing to do with the mod.
#
#   tools/forge16-install-test.sh <release jar> <work dir> [1.6.4|1.6.3]
#
# Logs: <work dir>/server/out.log, <work dir>/client/client.log; screenshots in <work dir>/client/game/screenshots.
set -u
TOOLS=$(dirname "$(readlink -f "$0")")
JAR=$(readlink -f "$1")
W=$(readlink -m "$2")
JAVA8=${JAVA8:-java}
GRADLE_CACHE=${GRADLE_USER_HOME:-$HOME/.gradle}/caches
VOLDELOOM=$GRADLE_CACHE/voldeloom
MODULES=$GRADLE_CACHE/modules-2/files-2.1
MC=${3:-1.6.4}
# The Forge build and the launchwrapper of each game, from the universal jar's version.json and the installer's
# install_profile.json. Forge 1.6.3-9.11.0.878 has a broken server manifest: its Class-Path names
# libraries/.../launchwrapper/1.3/launchwrapper-1.3.jar, while the installer downloads 1.7 into .../1.7/, and
# launchwrapper 1.3 itself is too old for its FML (NoSuchFieldError: Launch.blackboard). So a stock 1.6.3 server stops
# with ClassNotFoundException: net.minecraft.launchwrapper.Launch; as server owners did, 1.7 is also put on the 1.3 path.
case "$MC" in
    1.6.4) FORGE_VERSION=1.6.4-9.11.1.1345; LW=1.8 ;;
    1.6.3) FORGE_VERSION=1.6.3-9.11.0.878; LW=1.7 ;;
    *) echo "unsupported version $MC" >&2; exit 2 ;;
esac
FORGE=$(ls "$MODULES"/net.minecraftforge/forge/$FORGE_VERSION/*/forge-$FORGE_VERSION-universal.jar | head -1)

rm -rf "$W"
mkdir -p "$W/server/mods" "$W/client/game/mods" "$W/client/natives" "$W/client/assets" "$W/libraries"

# group:artifact:version -> path of the jar, from the Gradle cache or downloaded into <work dir>/libraries.
lib() {
    local g=${1%%:*} rest=${1#*:} a v path
    a=${rest%%:*}
    v=${rest#*:}
    path=$(ls "$MODULES/$g/$a/$v"/*/"$a-$v.jar" 2>/dev/null | head -1)
    if [ -z "$path" ]; then
        path="$W/libraries/$a-$v.jar"
        curl -sfL -o "$path" "https://repo1.maven.org/maven2/${g//.//}/$a/$v/$a-$v.jar" \
            || curl -sfL -o "$path" "https://libraries.minecraft.net/${g//.//}/$a/$v/$a-$v.jar" \
            || { echo "cannot fetch $1" >&2; exit 1; }
    fi
    echo "$path"
}

# What the universal jar's manifest Class-Path expects next to it on a server.
SERVER_LIBS="net.minecraft:launchwrapper:$LW org.ow2.asm:asm-all:4.1 lzma:lzma:0.0.1 net.sf.jopt-simple:jopt-simple:4.5
    org.scala-lang:scala-library:2.10.2 org.scala-lang:scala-compiler:2.10.2"
for coords in $SERVER_LIBS; do
    g=${coords%%:*}; rest=${coords#*:}; a=${rest%%:*}; v=${rest#*:}
    mkdir -p "$W/server/libraries/${g//.//}/$a/$v"
    cp "$(lib "$coords")" "$W/server/libraries/${g//.//}/$a/$v/$a-$v.jar" || exit 1
done
if [ "$MC" = 1.6.3 ]; then
    mkdir -p "$W/server/libraries/net/minecraft/launchwrapper/1.3"
    cp "$W/server/libraries/net/minecraft/launchwrapper/1.7/launchwrapper-1.7.jar" \
        "$W/server/libraries/net/minecraft/launchwrapper/1.3/launchwrapper-1.3.jar"
fi
cp "$FORGE" "$W/server/forge-universal.jar"
cp "$(ls "$VOLDELOOM"/minecraft-$MC-server-*.jar | grep -v etag | head -1)" "$W/server/minecraft_server.$MC.jar"
cp "$JAR" "$W/server/mods/"
cp "$JAR" "$W/client/game/mods/"
cp $(find "$VOLDELOOM/natives" -path "*/$MC-*" -name '*.so') "$W/client/natives/"
printf "online-mode=false\ngamemode=1\n" > "$W/server/server.properties"
echo "dev" > "$W/server/ops.txt"
echo "6000 join 127.0.0.1:25565" > "$W/client/game/overflight-autoshot"

# The server reads its console from a fifo kept open on fd 3.
mkfifo "$W/server/in"
(cd "$W/server" && cat in | timeout 900 "$JAVA8" -Xmx512m -Doverflight.test="$W" -jar forge-universal.jar nogui \
    > out.log 2>&1) &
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

# The 1.6 launcher's order: libraries (Forge's own first), then the vanilla client jar.
CP="$FORGE"
for coords in $SERVER_LIBS com.google.guava:guava:14.0 org.apache.commons:commons-lang3:3.1 commons-io:commons-io:2.4 \
    argo:argo:2.25_fixed org.bouncycastle:bcprov-jdk15on:1.47 com.google.code.gson:gson:2.2.2 \
    net.java.jinput:jinput:2.0.5 net.java.jutils:jutils:1.0.0 org.lwjgl.lwjgl:lwjgl:2.9.0 \
    org.lwjgl.lwjgl:lwjgl_util:2.9.0 com.paulscode:codecjorbis:20101023 com.paulscode:codecwav:20101023 \
    com.paulscode:libraryjavasound:20101123 com.paulscode:librarylwjglopenal:20100824 \
    com.paulscode:soundsystem:20120107; do
    CP="$CP:$(lib "$coords")" || exit 1
done
CP="$CP:$(ls "$VOLDELOOM"/minecraft-$MC-client-*.jar | grep -v etag | head -1)"
(cd "$W/client" && LIBGL_ALWAYS_SOFTWARE=1 timeout 400 xvfb-run -a -s "-screen 0 1280x720x24 +extension RANDR" \
    "$JAVA8" -Xmx768m -Doverflight.test="$W" -Djava.library.path="$W/client/natives" \
    -Dfml.ignoreInvalidMinecraftCertificates=true -cp "$CP" \
    net.minecraft.launchwrapper.Launch --username Dev --session - --version $MC --gameDir "$W/client/game" \
    --assetsDir "$W/client/assets" --tweakClass cpw.mods.fml.common.launcher.FMLTweaker > client.log 2>&1)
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
