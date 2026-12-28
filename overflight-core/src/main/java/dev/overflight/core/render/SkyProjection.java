package dev.overflight.core.render;

import dev.overflight.core.trail.TrailPoint;
import dev.overflight.core.trail.TrailSettings;

/**
 * Maps things that are genuinely kilometres away onto a shell drawn a few
 * hundred blocks from the camera.
 *
 * An aircraft at FL350 is 10 668 m up, thirty times the build limit, and no
 * renderer will draw geometry out there. Instead everything is placed on a
 * sphere of fixed radius in the direction it really lies, and scaled so it
 * subtends the angle it really would. The sky looks correct, nothing approaches
 * the far clip plane, and level-of-detail mods that rewrite the terrain depth
 * range never come into it.
 */
public final class SkyProjection {
    /** Mean radius of the Earth, for the curvature of the sky. */
    private static final double EARTH_RADIUS_M = 6371000.0;
    /** How far the planet drops away below level, per square metre of distance squared. */
    private static final double DROP = 1.0 / (2.0 * EARTH_RADIUS_M);

    public final double shellRadius;

    public SkyProjection(double shellRadius) {
        this.shellRadius = shellRadius;
    }

    /**
     * Projects a world point onto the shell, in coordinates relative to the
     * camera. Writes x, y, z into {@code out} and returns the true distance,
     * which callers need to scale sizes by.
     */
    public double project(double px, double py, double pz,
                          double camX, double camY, double camZ, double[] out) {
        double dx = px - camX;
        double dz = pz - camZ;
        // The world is flat and the planet is not. Something at a constant
        // height over a sphere drops away below the observer's level by the
        // square of its distance over twice the radius: 1.8 km at 150 km, a
        // sixth of a cruising altitude. That is what bends a long trail into
        // a slight arc and draws its far end down towards the horizon; on a
        // flat world it would run off straight to a vanishing point instead.
        double dy = py - camY - (dx * dx + dz * dz) * DROP;
        double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (distance < 1.0e-6) {
            out[0] = 0.0;
            out[1] = 0.0;
            out[2] = 0.0;
            return distance;
        }
        double k = shellRadius / distance;
        out[0] = dx * k;
        out[1] = dy * k;
        out[2] = dz * k;
        return distance;
    }

    /**
     * Whether a stretch of trail is certain to be off screen: everything within
     * {@code reach} metres of the straight line between two points, and within
     * {@code angle} radians more as seen from the camera, lies outside the cone
     * {@link TrailSettings#viewCos} describes. Errs towards saying no. Says no
     * for anything around the camera, and for coordinates that are not numbers.
     */
    static boolean offScreen(TrailPoint p0, TrailPoint p1, double reach, double angle,
                             double camX, double camY, double camZ, TrailSettings settings) {
        double hx = (p1.x - p0.x) * 0.5;
        double hy = (p1.y - p0.y) * 0.5;
        double hz = (p1.z - p0.z) * 0.5;
        double dx = p0.x + hx - camX;
        double dz = p0.z + hz - camZ;
        double level = dx * dx + dz * dz;
        double dy = p0.y + hy - camY - level * DROP;
        double distance = Math.sqrt(level + dy * dy);

        // A ball round the middle that holds all of it. Bending the flat world
        // over the planet, as project() does, stretches it by no more than its
        // distance over the radius.
        double ball = Math.sqrt(hx * hx + hy * hy + hz * hz) + reach;
        ball *= 1.0 + (Math.sqrt(level) + ball) / EARTH_RADIUS_M;
        ball += angle * (distance + ball);

        // For a point q in the ball round m, view.q <= view.m + ball and
        // |q| >= |m| - ball, so this puts every one of them outside the cone.
        double toward = dx * settings.viewX + dy * settings.viewY + dz * settings.viewZ;
        return distance - ball > 1.0
                && toward + ball * (1.0 + Math.abs(settings.viewCos)) < settings.viewCos * distance;
    }

    /**
     * Whether anything within {@code reach} metres of a point could be on
     * screen. Most of the sky is not, and building it is most of the cost.
     */
    static boolean inView(double px, double py, double pz, double reach,
                          double camX, double camY, double camZ, TrailSettings settings) {
        double dx = px - camX;
        double dz = pz - camZ;
        double level = dx * dx + dz * dz;
        double dy = py - camY - level * DROP;
        double distance = Math.sqrt(level + dy * dy);
        return distance < 1.0 || dx * settings.viewX + dy * settings.viewY + dz * settings.viewZ
                >= settings.viewCos * distance - reach;
    }

    /**
     * How large something of the given real size should be drawn on the shell to
     * subtend the correct angle from where it actually is.
     */
    public double scaleFor(double distance) {
        return distance < 1.0e-6 ? 0.0 : shellRadius / distance;
    }

    /**
     * Aerial perspective: a trail far off is seen through a long slant of air and
     * is fainter (photos: distant trails near the horizon are barely there).
     * Nothing within 80 km; fades to 40 % by 300 km.
     */
    public static double haze(double distance) {
        double raw = (distance - 80000.0) / 220000.0;
        double t = raw != raw ? 0.0 : Math.min(1.0, Math.max(0.0, raw));
        return 1.0 - 0.6 * t * t * (3.0 - 2.0 * t);
    }
}
