package dev.overflight.forge17;

import java.io.File;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import net.minecraft.client.Minecraft;

/**
 * Optional bridge to Angelica's shader pipeline (the Iris port), by reflection so that nothing is needed at
 * compile time. While a shader pack is active the pipeline picks the program from the current phase, so the
 * trails are drawn under a sky phase that has a textured program.
 */
final class IrisCompat {

    private static boolean resolved;
    private static Method getPipelineManager;
    private static Method getPipeline;
    private static Method getPhase;
    private static Method setPhase;
    private static Class<?> phaseClass;
    private static String wanted;
    private static boolean logged;

    private IrisCompat() {}

    private static void resolve() {
        resolved = true;
        try {
            Class<?> iris = Class.forName("net.coderbot.iris.Iris");
            phaseClass = Class.forName("net.coderbot.iris.pipeline.WorldRenderingPhase");
            Class<?> manager = Class.forName("net.coderbot.iris.pipeline.PipelineManager");
            Class<?> pipeline = Class.forName("net.coderbot.iris.pipeline.WorldRenderingPipeline");
            getPipelineManager = iris.getMethod("getPipelineManager");
            getPipeline = manager.getMethod("getPipelineNullable");
            getPhase = pipeline.getMethod("getPhase");
            setPhase = pipeline.getMethod("setPhase", phaseClass);
            wanted = readWanted();
        } catch (ReflectiveOperationException | LinkageError e) {
            getPipelineManager = null;
        }
    }

    /** The phase to draw under; a development flag file overrides it so that choices can be compared in CI. */
    private static String readWanted() {
        File f = new File(Minecraft.getMinecraft().mcDataDir, "overflight-irisphase");
        if (f.exists()) {
            try {
                return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).trim();
            } catch (java.io.IOException e) {
                // fall through to the default
            }
        }
        return "SUN";
    }

    /** Returns the previous phase to hand back to {@link #leave}, or null when no shader pipeline is active. */
    @SuppressWarnings({ "unchecked", "rawtypes" })
    static Object enter() {
        if (!resolved) {
            resolve();
        }
        if (getPipelineManager == null || "none".equalsIgnoreCase(wanted)) {
            return null;
        }
        try {
            Object pipeline = getPipeline.invoke(getPipelineManager.invoke(null));
            if (pipeline == null) {
                return null;
            }
            Object old = getPhase.invoke(pipeline);
            if (!logged) {
                logged = true;
                Overflight17.LOG.info("Shader pipeline " + pipeline.getClass().getSimpleName() + ", phase at the end of the sky: " + old + ", drawing under " + wanted);
            }
            setPhase.invoke(pipeline, Enum.valueOf((Class<Enum>) phaseClass, wanted));
            return old;
        } catch (ReflectiveOperationException | RuntimeException e) {
            getPipelineManager = null;
            Overflight17.LOG.warn("Shader pipeline bridge switched off", e);
            return null;
        }
    }

    static void leave(Object old) {
        if (old == null || getPipelineManager == null) {
            return;
        }
        try {
            Object pipeline = getPipeline.invoke(getPipelineManager.invoke(null));
            if (pipeline != null) {
                setPhase.invoke(pipeline, old);
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            getPipelineManager = null;
        }
    }
}
