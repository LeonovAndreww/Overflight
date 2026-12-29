package dev.overflight.forge;

import net.minecraftforge.fml.ModList;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Locale;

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
    private static Method packName;
    private static Method pipelineManager;
    private static Field renderTargets;
    private static String knownName;
    private static Sky knownSky = Sky.KEPT;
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

    /** What a pack does with what is drawn in its sky. */
    private enum Sky {
        /** Keeps it and lays its clouds over it, as nearly all do. */
        KEPT,
        /** Photon keeps what is put in the right buffer, which none of its programs does; see SkyBuffer. */
        IN_BUFFER,
        /**
         * Solas paints its own sky over everything, and Bliss takes it for something in front of
         * the world. The trails go out after the world there, so the ground hides them but the
         * pack's clouds do not.
         */
        LOST,
    }

    /** Whether trails go out with the sky, given what the settings ask for. */
    public static boolean drawInSky(boolean asked) {
        Sky sky = sky();
        return sky == Sky.KEPT ? asked : sky == Sky.IN_BUFFER;
    }

    static boolean photon() {
        return sky() == Sky.IN_BUFFER;
    }

    /** Told by the name of the pack's file: Iris offers nothing better. */
    private static Sky sky() {
        if (!inUse()) {
            return Sky.KEPT;
        }
        String name = packName();
        if (!name.equals(knownName)) {
            knownName = name;
            String lower = name.toLowerCase(Locale.ROOT);
            // Photonics is something else, an add-on for other packs.
            knownSky = lower.matches(".*photon(?!ics).*") ? Sky.IN_BUFFER
                    : lower.contains("solas") || lower.contains("bliss") ? Sky.LOST : Sky.KEPT;
        }
        return knownSky;
    }

    private static String packName() {
        try {
            Object name = packName == null ? null : packName.invoke(null);
            return name == null ? "" : name.toString();
        } catch (ReflectiveOperationException | RuntimeException e) {
            return "";
        }
    }

    /**
     * The OpenGL name of the buffer Photon gathers the light of the sun and moon in, or 0.
     * Every Iris keeps its buffers in the same place, though not for others to use.
     */
    static int skyBuffer() {
        if (!photon() || pipelineManager == null) {
            return 0;
        }
        try {
            Object manager = pipelineManager.invoke(null);
            Object pipeline = manager.getClass().getMethod("getPipelineNullable").invoke(manager);
            if (pipeline == null) {
                return 0;
            }
            if (renderTargets == null || renderTargets.getDeclaringClass() != pipeline.getClass()) {
                renderTargets = pipeline.getClass().getDeclaredField("renderTargets");
                renderTargets.setAccessible(true);
            }
            Object targets = renderTargets.get(pipeline);
            Object first = targets.getClass().getMethod("get", int.class).invoke(targets, 0);
            return first == null ? 0 : mainTexture(first);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return 0;
        }
    }

    private static int mainTexture(Object target) throws ReflectiveOperationException {
        try {
            return (Integer) target.getClass().getMethod("getMainTexture").invoke(target);
        } catch (InvocationTargetException e) {
            // Iris 1.12 for 26.3 may be drawing in Vulkan, so it only has the game's own object, which in
            // OpenGL still knows the name.
            Field texture = target.getClass().getDeclaredField("mainGpuTexture");
            texture.setAccessible(true);
            Object main = texture.get(target);
            return (Integer) main.getClass().getMethod("glId").invoke(main);
        }
    }

    /** The projection the world is drawn with, which later versions of the game hand only to the GPU, or null. */
    static Object projection() {
        try {
            Class<?> type = Class.forName("net.irisshaders.iris.uniforms.CapturedRenderingState");
            return type.getMethod("getGbufferProjection").invoke(type.getField("INSTANCE").get(null));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return null;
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
        // The pack's name and its buffers are Iris's own business; without them every pack is like any other.
        for (String iris : new String[] {"net.irisshaders.iris.Iris", "net.coderbot.iris.Iris"}) {
            try {
                Class<?> type = Class.forName(iris);
                packName = type.getMethod("getCurrentPackName");
                pipelineManager = type.getMethod("getPipelineManager");
                break;
            } catch (ReflectiveOperationException | LinkageError e) {
                packName = null;
                pipelineManager = null;
            }
        }
    }
}
