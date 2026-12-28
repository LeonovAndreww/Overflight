package dev.overflight.core.trail;

/**
 * How bright a piece of trail looks from where the camera is standing.
 *
 * Ice crystals scatter light strongly forward, so a trail seen towards the sun
 * blazes while an identical one in the opposite half of the sky is a faint grey
 * line. Leaving this out is what makes drawn-on contrails look flat, so it is
 * worth the handful of operations per point.
 */
public final class Scattering {
    /** Asymmetry of the phase function. Ice crystals sit near 0.8, strongly forward. */
    private static final double ICE_ASYMMETRY = 0.78;
    /** Soot scatters much more evenly than ice, and absorbs besides. */
    private static final double SOOT_ASYMMETRY = 0.35;

    private Scattering() {}

    /**
     * Brightness multiplier for one point.
     *
     * @param cosViewSun cosine of the angle between the direction the camera is
     *                   looking and the direction of the sun
     * @param soot       0 for a clean ice trail, 1 for black smoke
     */
    public static double brightness(double cosViewSun, double soot) {
        return brightness(cosViewSun, soot, sideways(soot));
    }

    /**
     * What brightness is measured against: light scattered square to the sun, so
     * a trail across the sky reads as 1.0 and only the ones near the sun climb
     * above it. The same all along a trail.
     */
    public static double sideways(double soot) {
        return falloff(0.0, asymmetry(soot));
    }

    /** As above, with {@link #sideways} worked out beforehand. */
    public static double brightness(double cosViewSun, double soot, double sideways) {
        double boost = sideways / falloff(cosViewSun, asymmetry(soot));

        // Soot absorbs rather than glows, so it barely brightens whatever the angle.
        double ceiling = 4.0 * (1.0 - soot) + 1.2 * soot;
        double floor = 0.55 + 0.25 * soot;
        return clamp(boost, floor, ceiling);
    }

    /**
     * How white a trail is, from the brightness above: a trail across the sky
     * from the sun is a shaded grey-white, not paper white, and only towards
     * the sun does it reach full white. Drawn white everywhere and made only
     * fainter away from the sun, trails looked lit from inside.
     */
    public static double shade(double brightness) {
        double t = (brightness - 0.55) / (2.0 - 0.55);
        t = t > 0.0 ? (t > 1.0 ? 1.0 : t) : 0.0;
        return 0.76 + 0.24 * t * t * (3.0 - 2.0 * t);
    }

    private static double asymmetry(double soot) {
        return ICE_ASYMMETRY * (1.0 - soot) + SOOT_ASYMMETRY * soot;
    }

    /**
     * What the Henyey-Greenstein phase function divides by. Its other factors do
     * not depend on the angle, and cancel out of the comparison above.
     */
    private static double falloff(double cosTheta, double g) {
        double denom = 1.0 + g * g - 2.0 * g * cosTheta;
        return denom * Math.sqrt(denom);
    }

    private static double clamp(double v, double min, double max) {
        // NaN (a degenerate view or sun direction) falls to the floor rather than
        // spreading through every colour of the trail.
        return v > min ? (v > max ? max : v) : min;
    }
}
