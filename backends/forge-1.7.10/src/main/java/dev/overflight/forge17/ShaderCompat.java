package dev.overflight.forge17;

import java.lang.reflect.Method;
import java.util.Locale;

/**
 * Detects a shader pack (Angelica's Iris port) whose sky shader mangles the colour of sky geometry,
 * so that {@link SkyDraw} can pre-compensate. Everything is reflective: Angelica is optional.
 *
 * Complementary Reimagined/Unbound and the Voxels packs built on it run
 * {@code color.rgb *= color.rgb * smoothstep(sqrt(max(VdotU, 0)))} on everything in the sky but the sun
 * and moon: the colour is squared and faded towards the horizon, which turns a light trail black.
 */
final class ShaderCompat {

    private static final long RECHECK_MS = 1000L;

    private static Method packName;
    private static boolean resolved;
    private static boolean squaresSkyColour;
    private static long lastCheck;
    private static boolean logged;

    private ShaderCompat() {}

    /** Whether the active pack squares the colour of sky geometry. Cheap: re-checks once a second. */
    static boolean squaresSkyColour() {
        long now = System.currentTimeMillis();
        if (now - lastCheck < RECHECK_MS) {
            return squaresSkyColour;
        }
        lastCheck = now;
        String name = currentPackName();
        boolean now2 = matches(name);
        if (now2 != squaresSkyColour || !logged) {
            logged = true;
            Overflight17.LOG.info("Shader pack '" + name + "': compensating squared sky colour: " + now2);
        }
        squaresSkyColour = now2;
        return squaresSkyColour;
    }

    static boolean matches(String name) {
        if (name == null) {
            return false;
        }
        String n = name.toLowerCase(Locale.ROOT);
        return n.contains("complementary") || n.contains("reimagined") || n.contains("unbound")
            || n.contains("rethinking") || n.contains("better voxels") || n.contains("bettervoxels");
    }

    private static String currentPackName() {
        if (!resolved) {
            resolved = true;
            try {
                packName = Class.forName("net.coderbot.iris.Iris").getMethod("getCurrentPackName");
            } catch (ReflectiveOperationException | LinkageError e) {
                packName = null; // no Angelica/Iris: nothing to compensate
            }
        }
        if (packName == null) {
            return null;
        }
        try {
            Object name = packName.invoke(null);
            return name instanceof String ? (String) name : null;
        } catch (ReflectiveOperationException | RuntimeException e) {
            packName = null;
            return null;
        }
    }

    /**
     * The factor the pack's shader multiplies the squared colour by for a direction with the given sine
     * of elevation: {@code smoothstep(sqrt(max(sinElevation, 0)))}.
     */
    static double packFade(double sinElevation) {
        double s = Math.sqrt(Math.max(sinElevation, 0.0));
        return s * s * (3.0 - 2.0 * s);
    }

    /**
     * The colour to hand the pack so that, after {@code c' * c' * fade}, it comes out as {@code wanted}.
     * The fade vanishes at the horizon, so it is floored; there the trail simply ends up dimmer.
     */
    static float precompensate(float wanted, double sinElevation) {
        double fade = Math.max(packFade(sinElevation), 0.35);
        double c = Math.sqrt(Math.max(wanted, 0.0f) / fade);
        return (float) Math.min(c, 1.0);
    }

    /**
     * The pack ignores vertex alpha, so a faint trail would come out as opaque as a dense one, and a warm
     * sunset tint as a saturated yellow. Fold the alpha into the brightness and pull the colour towards
     * grey so the trail reads as a pale, partly see-through streak instead.
     */
    static float[] soften(float r, float g, float b, float alpha) {
        float luma = 0.299f * r + 0.587f * g + 0.114f * b;
        float k = 0.9f * (float) Math.sqrt(Math.max(0.0f, Math.min(1.0f, alpha)));
        float s = 0.45f; // saturation kept
        return new float[] {
            (luma + (r - luma) * s) * k, (luma + (g - luma) * s) * k, (luma + (b - luma) * s) * k};
    }

    /** Below this pack fade a squared colour comes out as near-black however bright it was. */
    private static final double MIN_FADE = 0.15;

    /**
     * Whether the quad whose first vertex starts at {@code positions[offset]} sits so low that the pack's
     * fade would turn it black. The pack ignores vertex alpha, so skipping the quad is the only way to
     * make it vanish instead.
     */
    static boolean quadVanishes(float[] positions, int offset) {
        for (int k = 0; k < 4; k++) {
            int p = offset + k * 3;
            double len = Math.sqrt(positions[p] * positions[p] + positions[p + 1] * positions[p + 1]
                + positions[p + 2] * positions[p + 2]);
            double sinElevation = len > 1.0e-6 ? positions[p + 1] / len : 0.0;
            if (packFade(sinElevation) >= MIN_FADE) {
                return false;
            }
        }
        return true;
    }
}
