package dev.overflight.forge;

import net.minecraftforge.fml.ModList;

import java.lang.reflect.Method;

/**
 * Whether a shader pack is drawing the world.
 *
 * The sky shell has to sit further out under a shader pack than without one. A
 * pack replaces Minecraft's fog with its own atmosphere and handles emissive
 * geometry at any distance, so the shell can be far enough away to fall behind
 * the pack's clouds. Vanilla simply blends anything past its fog into the fog
 * colour, and a trail out there comes out grey.
 *
 * Asked through reflection so Iris stays an optional dependency and the mod
 * builds and runs without it. If Iris is installed but the question cannot be
 * answered, the answer is assumed to be yes: guessing wrong that way leaves a
 * pack behaving exactly as it does today, while guessing the other way would
 * change what people are already looking at.
 */
public final class ShaderPacks {
    private static final String API_CLASS = "net.irisshaders.iris.api.v0.IrisApi";

    private static boolean resolved;
    private static Object api;
    private static Method inUse;
    private static Method sunPathRotation;
    private static boolean irisPresent;
    private static String resolveError = "";

    private ShaderPacks() {}

    public static boolean inUse() {
        if (!resolved) {
            resolve();
        }
        if (inUse == null) {
            // Iris there but unreachable: assume a pack rather than change what
            // a pack user already sees.
            return irisPresent;
        }
        try {
            return Boolean.TRUE.equals(inUse.invoke(api));
        } catch (ReflectiveOperationException | RuntimeException e) {
            return irisPresent;
        }
    }

    /** One line for logs: why {@link #inUse()} answers what it does. */
    public static String diagnose() {
        if (!resolved) {
            resolve();
        }
        if (inUse == null) {
            return "iris present=" + irisPresent + ", isShaderPackInUse unreachable: " + resolveError;
        }
        try {
            return "iris present=" + irisPresent + ", isShaderPackInUse -> " + inUse.invoke(api);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return "iris present=" + irisPresent + ", invoke failed: " + e;
        }
    }

    /**
     * How far the active pack tilts the sun's daily path, in degrees.
     *
     * Packs routinely move the sun off Minecraft's own overhead track -- a
     * Complementary Unbound default is -40, which drops the noon sun to fifty
     * degrees and swings it to one side -- and a trail lit from where vanilla
     * thinks the sun is would then be brightest in the wrong half of the sky.
     * Iris knows the number because it needs it for shadows, so it is asked
     * rather than guessed, and every pack that declares one is handled without
     * knowing anything about that pack.
     */
    public static float sunPathRotationDegrees() {
        if (!resolved) {
            resolve();
        }
        if (sunPathRotation == null || !inUse()) {
            return 0.0f;
        }
        try {
            Object value = sunPathRotation.invoke(api);
            return value instanceof Float ? (Float) value : 0.0f;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return 0.0f;
        }
    }

    /**
     * Which of the shader pack's programs draws trails with the sky.
     *
     * Drawn in the sky phase, the pack's clouds go over the trails whichever
     * program draws them; the program only decides what the pack does to
     * their colour. That differs from pack to pack, so each way gets its own
     * pipeline, and switching is instant.
     */
    public enum SkyProgram {
        /**
         * The pack's program for eyes that glow in the dark, which every pack
         * keeps simple: the colour, brought to the pack's own scale, added to
         * what is behind it as faintly as the opacity says. Added light can
         * only brighten a sky, so a trail is never darker than the sky around
         * it.
         */
        EYES("eyes", "EMISSIVE_ENTITIES"),
        /**
         * The pack's textured sky, the sun and moon's program. Complementary
         * squares the colour there and ignores the vertex alpha, which turns
         * trails into dark solid lines.
         */
        SKY("sky", "SKY_TEXTURED"),
        /** The pack's plain textured program, lit and fogged like a particle. */
        TEXTURED("textured", "TEXTURED");

        public final String id;
        final String irisName;

        SkyProgram(String id, String irisName) {
            this.id = id;
            this.irisName = irisName;
        }
    }

    private static volatile SkyProgram skyProgram = SkyProgram.EYES;

    public static SkyProgram skyProgram() {
        return skyProgram;
    }

    public static void skyProgram(SkyProgram value) {
        skyProgram = value;
    }

    /**
     * Has Iris draw {@code pipeline} with the shader pack's program for
     * {@code choice}. It has to be one of the pack's: anything else Iris lets
     * draw on the game's own screen, which the pack then paints over. Needs
     * Iris API 0.3; does nothing without it.
     *
     * @return whether Iris took it
     */
    public static boolean assignSkyProgram(Object pipeline, SkyProgram choice) {
        if (!resolved) {
            resolve();
        }
        if (api == null) {
            return false;
        }
        try {
            Class<?> programs = Class.forName("net.irisshaders.iris.api.v0.IrisProgram");
            Object program = enumValue(programs, choice.irisName);
            for (Method method : api.getClass().getMethods()) {
                if (method.getName().equals("assignPipeline") && method.getParameterCount() == 2
                        && method.getParameterTypes()[1] == programs) {
                    method.invoke(api, pipeline, program);
                    return true;
                }
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            // An Iris without the method: the trails still draw, just without
            // the pack's sky treatment.
        }
        return false;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object enumValue(Class<?> type, String name) {
        return Enum.valueOf((Class) type, name);
    }

    private static void resolve() {
        resolved = true;
        // Forge has no Iris of its own: the port is Oculus (mod id "oculus"), same API classes.
        irisPresent = ModList.get().isLoaded("iris") || ModList.get().isLoaded("oculus");
        if (!irisPresent) {
            return;
        }
        try {
            Class<?> type = Class.forName(API_CLASS);
            api = type.getMethod("getInstance").invoke(null);
            inUse = type.getMethod("isShaderPackInUse");
        } catch (ReflectiveOperationException | RuntimeException e) {
            resolveError = e.toString();
            api = null;
            inUse = null;
            sunPathRotation = null;
        }
        // Older ports (Oculus) lack this one; that must not hide the methods above.
        try {
            sunPathRotation = Class.forName(API_CLASS).getMethod("getSunPathRotation");
        } catch (ReflectiveOperationException | RuntimeException e) {
            sunPathRotation = null;
        }
    }
}
