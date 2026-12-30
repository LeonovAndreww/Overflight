#!/usr/bin/env bash
# Linux/Mesa EGL regression test. Pass a classpath with LWJGL 3.3.3 (core,
# OpenGL, EGL, and core/OpenGL Linux natives), e.g. '/path/to/jars/*'.
set -euo pipefail
cp_gl=${1:?Usage: check_sky_buffer_gl.sh 'path/to/lwjgl/jars/*'}
root=$(cd "$(dirname "$0")/.." && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
java=${JAVA_HOME:+$JAVA_HOME/bin/}java
javac=${JAVA_HOME:+$JAVA_HOME/bin/}javac
export EGL_PLATFORM=${EGL_PLATFORM:-surfaceless}
export LIBGL_ALWAYS_SOFTWARE=${LIBGL_ALWAYS_SOFTWARE:-1}
export MESA_SHADER_CACHE_DISABLE=true
for source in "$root"/backends/*/src/main/java/dev/overflight/*/SkyBuffer.java; do
    package=$(sed -n 's/^package \(.*\);$/\1/p' "$source")
    echo "$source"
    rm -rf "$work/classes"
    mkdir "$work/classes"
    sed "s/^package dev.overflight.fabric;/package $package;/" \
        "$root/tools/SkyBufferStateTest.java" > "$work/SkyBufferStateTest.java"
    cat > "$work/ShaderPacks.java" <<JAVA
package $package;
final class ShaderPacks {
    static int skyBuffer() { return SkyBufferStateTest.Target.texture; }
}
JAVA
    "$javac" -cp "$cp_gl" -d "$work/classes" "$source" \
        "$root/overflight-core/src/main/java/dev/overflight/core/render/MeshBuffer.java" \
        "$work/SkyBufferStateTest.java" "$work/ShaderPacks.java"
    "$java" -cp "$cp_gl:$work/classes" "$package.SkyBufferStateTest"
done
