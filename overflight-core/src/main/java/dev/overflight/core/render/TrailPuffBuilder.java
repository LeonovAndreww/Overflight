package dev.overflight.core.render;

import dev.overflight.core.traffic.Flight;
import dev.overflight.core.trail.Noise;
import dev.overflight.core.trail.Scattering;
import dev.overflight.core.trail.Trail;
import dev.overflight.core.trail.TrailPoint;
import dev.overflight.core.trail.TrailSettings;

import java.util.List;

/**
 * The part of an ageing trail a ribbon cannot draw.
 *
 * A ribbon is a strip with a picture in it: however the picture is painted,
 * the trail stays a strip of constant shape. Photographs show something else.
 * One edge of an old trail stays a fairly clean line while the other spreads
 * like cloud; ice that has grown heavy falls out of it in streaks that lean
 * back with the wind shear; its density is uneven along its length, and as it
 * dissolves it breaks into pieces, leaving short remnants hanging on their own.
 *
 * So the ribbon is kept as the line, and this lays soft sprites over it for
 * the rest: puffs drifting off to one side, and fall streaks hanging below.
 *
 * Every sprite belongs to a moment of emission, on a grid of those moments,
 * so it is the same sprite from one frame to the next and nothing crawls. The
 * grid thins as the trail spreads, since a wide trail needs fewer, larger
 * sprites; a sprite leaving the grid fades out over a stretch of spreading
 * rather than vanishing, while its neighbours have grown to cover it.
 */
public final class TrailPuffBuilder {
    /** Seconds of flight between sprites on the finest grid. A power of two. */
    private static final double BASE_STEP_S = 0.5;
    /** Sprite spacing as a fraction of the trail's half-width. */
    private static final double SPACING = 0.55;
    /** Atlas columns: three wisps, a streak and three clumps of granules. */
    private static final int VARIANTS = 7;
    private static final int STREAK = 3;
    private static final int GRANULES = 4;
    private static final int GRANULE_KINDS = 3;
    /** The share of flights whose trail winds into a coil as it breaks up. */
    private static final double COILING_SHARE = 0.12;
    /** Sprites to a turn of the coil, close up. A power of two. */
    private static final double COIL_SAMPLES = 16.0;
    /** Smallest sprite worth drawing, as an angle in radians. */
    private static final double MIN_ANGULAR_HALF_SIZE = 1.5e-4;
    /** Spread below which a trail has no sprites yet. */
    private static final double SPREAD_MIN = 0.02;
    /** Opacity below which a sprite is not worth its quad. */
    private static final float FAINT = 0.004f;

    private final TrailPoint at = new TrailPoint();
    private final double[] centre = new double[3];
    private final double[] a = new double[3];
    private final double[] b = new double[3];
    private final float[] v0 = new float[3];
    private final float[] v1 = new float[3];
    private final float[] v2 = new float[3];
    private final float[] v3 = new float[3];
    /** Noise read along the trail: density in three octaves, and each puff's strength. */
    private final Noise.Track[] octaves = {new Noise.Track(), new Noise.Track(), new Noise.Track()};
    private final Noise.Track[] strengths = {new Noise.Track(), new Noise.Track()};
    /** For the trail being drawn; see {@link Scattering#sideways}. */
    private double sideways;

    /**
     * How far one side of the trail has spread, 0 to 1.
     *
     * By age, since spreading is what time does to a trail; and by how much of
     * its life it has lived, so that a trail made to last only minutes still
     * gets to spread before it goes.
     */
    public static double spread(double age, double life) {
        return Math.max(smoothstep(120.0, 900.0, age), smoothstep(0.2, 0.7, life));
    }

    /** See {@link TrailMeshBuilder#build} for the lighting parameters. */
    public void build(Trail trail, double camX, double camY, double camZ,
                      double sunX, double sunY, double sunZ, double illumination,
                      double tintR, double tintG, double tintB,
                      SkyProjection projection, TrailSettings settings, MeshBuffer out) {
        List<TrailPoint> points = trail.points;
        if (illumination <= 0.0 || points.size() < 2) {
            return;
        }

        double heading = trail.flight.heading;
        double speed = Math.max(trail.flight.groundSpeedMs, 1.0);
        double forwardX = Math.sin(heading);
        double forwardZ = -Math.cos(heading);
        // Which way the shear carries the spreading side. One per flight.
        double sideSign = ((trail.flight.id * 0x9E3779B97F4A7C15L) & (1L << 33)) != 0 ? 1.0 : -1.0;
        double sideX = Math.cos(heading) * sideSign;
        double sideZ = Math.sin(heading) * sideSign;

        double soot = trail.sootFraction;
        sideways = Scattering.sideways(soot);
        float red = (float) ((1.0 - 0.86 * soot) * tintR);
        float green = (float) ((1.0 - 0.87 * soot) * tintG);
        float blue = (float) ((1.0 - 0.88 * soot) * tintB);
        long flightSeed = trail.flight.id;

        double newest = points.get(0).emitTime;
        double oldest = points.get(points.size() - 1).emitTime;
        // A walk down an infinite or NaN time line would never end.
        if (!(Math.abs(newest) < 1.0e12) || !(Math.abs(oldest) < 1.0e12)) {
            return;
        }

        if (hash(0, flightSeed, 90) < COILING_SHARE) {
            coils(trail, newest, oldest, forwardX, forwardZ, red, green, blue, soot,
                    camX, camY, camZ, sunX, sunY, sunZ, illumination, projection, settings, out);
        }

        double emitTime = Math.floor(newest / BASE_STEP_S) * BASE_STEP_S;
        int segment = 0;

        int judged = -1;
        boolean bare = false;
        while (emitTime > oldest) {
            while (segment + 2 < points.size() && points.get(segment + 1).emitTime > emitTime) {
                segment++;
            }
            TrailPoint newer = points.get(segment);
            TrailPoint older = points.get(segment + 1);
            if (segment != judged) {
                judged = segment;
                bare = bare(newer, older, camX, camY, camZ, settings);
            }
            if (bare) {
                // Nothing here to draw; walk on along the same lines, so that the
                // grid beyond does not depend on where the camera is looking.
                emitTime = skip(newer, older, emitTime, speed);
                continue;
            }
            interpolate(newer, older, emitTime, at);
            double spacing = SPACING * at.halfWidth / speed / BASE_STEP_S;

            // The cheap tests first: opacity is a field, spread is two smoothsteps.
            double spread = at.opacity > FAINT ? spread(at.age, at.life) : 0.0;
            if (spread > SPREAD_MIN
                    && SkyProjection.inView(at.x, at.y, at.z, at.halfWidth * 3.5,
                            camX, camY, camZ, settings)) {
                long index = Math.round(emitTime / BASE_STEP_S);
                int rank = index == 0 ? 63 : Long.numberOfTrailingZeros(index);
                // Leaving the grid: fade over a whole level of spreading.
                // The logarithm only where it can make a difference.
                double presence = rank > Math.getExponent(spacing) ? 1.0
                        : 1.0 - smoothstep(rank, rank + 1.0, spacing <= 1.0 ? 0.0 : log2(spacing));
                if (presence > 0.01) {
                    puffs(index, flightSeed, presence, spread, forwardX, forwardZ, sideX, sideZ,
                            red, green, blue, soot, camX, camY, camZ, sunX, sunY, sunZ,
                            illumination, projection, settings, out);
                }
            }

            emitTime = stepBack(emitTime, level(spacing));
        }
    }

    /** How many times over the grid has doubled its step where the trail is this wide. */
    static int level(double halfWidth, double speed) {
        return level(SPACING * halfWidth / speed / BASE_STEP_S);
    }

    /** The same from the spacing wanted, in steps of the finest grid. */
    private static int level(double spacing) {
        // The binary exponent is the whole part of the logarithm.
        return spacing >= 2.0 ? Math.min(Math.getExponent(spacing), 40) : 0;
    }

    /** The next line of the grid back from one, at a given level. */
    static double stepBack(double emitTime, int level) {
        if (level == 0) {
            // Every coarser step is an exact multiple of the finest grid.
            return emitTime - BASE_STEP_S;
        }
        double step = BASE_STEP_S * (1L << level);
        double next = Math.floor(emitTime / step) * step;
        return next < emitTime ? next : next - step;
    }

    /**
     * As far back as one stride can go between two samples and still arrive
     * where single steps would have: to the first line at or past the older
     * sample, or to where the trail widens or narrows into another level.
     */
    static double skip(TrailPoint newer, TrailPoint older, double emitTime, double speed) {
        int level = level(halfWidth(newer, older, emitTime), speed);
        int last = level(older.halfWidth, speed);
        double step = BASE_STEP_S * (1L << level);
        if (level == last) {
            // The width only ever goes one way between two samples.
            return emitTime > older.emitTime
                    ? Math.floor(older.emitTime / step) * step : stepBack(emitTime, level);
        }
        double edge = BASE_STEP_S * (1L << Math.max(level, Math.min(last, level + 1))) * speed / SPACING;
        double crossing = newer.emitTime - (newer.emitTime - older.emitTime)
                * (edge - newer.halfWidth) / (older.halfWidth - newer.halfWidth);
        // Two lines short of it, and the rest by single steps: the crossing is
        // only as exact as the arithmetic.
        double line = (Math.floor(crossing / step) + 2.0) * step;
        boolean ahead = line < emitTime && line > older.emitTime
                && level(halfWidth(newer, older, line), speed) == level;
        return stepBack(ahead ? line : emitTime, level);
    }

    /** Whether a piece of trail has no sprite to show: too faint, too young or off screen. */
    private static boolean bare(TrailPoint newer, TrailPoint older,
                                double camX, double camY, double camZ, TrailSettings settings) {
        return Math.max(newer.opacity, older.opacity) < FAINT * 0.999
                || spread(Math.max(newer.age, older.age), Math.max(newer.life, older.life)) <= SPREAD_MIN
                || SkyProjection.offScreen(newer, older,
                        3.5 * Math.max(newer.halfWidth, older.halfWidth), 0.0,
                        camX, camY, camZ, settings);
    }

    private void puffs(long index, long seed, double presence, double spread,
                       double forwardX, double forwardZ, double sideX, double sideZ,
                       float red, float green, float blue, double soot,
                       double camX, double camY, double camZ,
                       double sunX, double sunY, double sunZ, double illumination,
                       SkyProjection projection, TrailSettings settings, MeshBuffer out) {
        double hw = at.halfWidth;

        // Uneven along its length, always; and as it dissolves the thin
        // stretches go first, leaving gaps with remnants hanging between them.
        double density = 0.55 + 0.45 * (0.5 + 0.5 * fbm(at.emitTime / 36.0, 17.0, octaves));
        double dissolve = smoothstep(0.55, 1.0, at.life);
        density = clamp01((density - 0.85 * dissolve) / Math.max(1.0 - 0.85 * dissolve, 0.05));
        double base = at.opacity * density * presence;
        if (base <= FAINT) {
            return;
        }

        // Puffs drifting off the spreading side: wider, fainter, sagging a
        // little, each lying at its own angle between the trail and the side.
        int count = spread > 0.4 ? 2 : 1;
        for (int k = 0; k < count; k++) {
            double strength = 0.3 + 1.2 * Math.max(0.0,
                    strengths[k].signed(at.emitTime / 3.6 + k * 13.1));
            float alpha = (float) (base * 0.9 * spread * strength);
            if (alpha <= FAINT) {
                continue;
            }
            double q = hash(index, seed, 30 + k);
            double reach = spread * hw * (0.6 + 1.4 * q);
            double along = (hash(index, seed, 40 + k) - 0.5) * reach * 0.8;
            double out1 = reach * (0.5 + 0.5 * q);
            double cx = at.x + sideX * out1 + forwardX * along;
            double cy = at.y - reach * 0.25 * q;
            double cz = at.z + sideZ * out1 + forwardZ * along;

            double size = (hw * 0.45 + reach * 0.35) * (0.35 + 0.5 * hash(index, seed, 45 + k));
            double angle = 0.25 + 0.4 * hash(index, seed, 50 + k);
            // Always a sharp angle, so its sine is positive.
            double cos = Math.cos(angle);
            double sin = Math.sqrt(1.0 - cos * cos);
            double axisX = forwardX * cos + sideX * sin;
            double axisZ = forwardZ * cos + sideZ * sin;
            int variant = (int) (hash(index, seed, 55 + k) * STREAK);

            sprite(cx, cy, cz, axisX, 0.0, axisZ, size * (1.6 + q), size * (0.5 + 0.4 * q),
                    variant, red, green, blue, alpha, soot, camX, camY, camZ,
                    sunX, sunY, sunZ, illumination, projection, settings, out);
        }

        // Cat tails: an old trail breaking up leaves a band of short fibres
        // lying across it, each a little askew, not just a fainter smear.
        if (dissolve > 0.15 && spread > 0.5 && hash(index, seed, 80) < 0.35) {
            int fibres = 2 + (int) (hash(index, seed, 81) * 2.0);
            double band = hw * (0.3 + 0.9 * hash(index, seed, 82));
            float fibreAlpha = (float) (base * 0.45 * smoothstep(0.15, 0.6, dissolve));
            for (int k = 0; k < fibres; k++) {
                double along = (hash(index, seed, 83 + k) - 0.5) * hw * 0.6;
                double tilt = (hash(index, seed, 90 + k) - 0.5) * 0.7;
                double cos = Math.cos(tilt);
                double sin = Math.sin(tilt);
                double axisX = sideX * cos + forwardX * sin;
                double axisZ = sideZ * cos + forwardZ * sin;
                double reach = band * (0.5 + 0.5 * hash(index, seed, 95 + k));
                double length = reach * 0.5;
                double width = Math.max(hw * 0.04, 12.0);
                sprite(at.x + sideX * reach * 0.6 + forwardX * along,
                        at.y - reach * 0.08,
                        at.z + sideZ * reach * 0.6 + forwardZ * along,
                        axisX, 0.0, axisZ, length, width,
                        (int) (hash(index, seed, 99 + k) * STREAK),
                        red, green, blue, fibreAlpha, soot, camX, camY, camZ,
                        sunX, sunY, sunZ, illumination, projection, settings, out);
            }
        }

        // Fall streaks: ice heavy enough to drop out, leaning back along the
        // trail as the wind below it moves differently. Soft and broad, and
        // bent: steep where it leaves the trail, leaning further as it falls,
        // drawn as two pieces so it curves. Thin straight ones read as lines
        // ruled across the trail.
        if (spread > 0.2 && hash(index, seed, 70) < 0.18) {
            double length = hw * (0.8 + 1.5 * hash(index, seed, 71)) * spread;
            double width = Math.max(hw * 0.2, 30.0) * (0.7 + 0.6 * hash(index, seed, 73));
            double lean = 0.95 - 0.35 * hash(index, seed, 72);
            double x = at.x + sideX * hw * 0.3;
            double y = at.y;
            double z = at.z + sideZ * hw * 0.3;
            float strength = (float) (base * 0.35 * spread);
            for (int piece = 0; piece < 2; piece++) {
                double angle = lean - 0.35 * piece;
                double cos = Math.cos(angle);
                double dirX = -forwardX * cos + sideX * 0.25;
                double dirY = -Math.sin(angle);
                double dirZ = -forwardZ * cos + sideZ * 0.25;
                double norm = Math.sqrt(dirX * dirX + dirY * dirY + dirZ * dirZ);
                dirX /= norm;
                dirY /= norm;
                dirZ /= norm;
                double half = length * 0.3;
                sprite(x + dirX * half, y + dirY * half, z + dirZ * half,
                        dirX, dirY, dirZ, half * 1.15, width * (1.0 + 0.4 * piece),
                        piece == 0 ? STREAK : (int) (hash(index, seed, 74) * STREAK),
                        red, green, blue, piece == 0 ? strength : strength * 0.6f, soot,
                        camX, camY, camZ, sunX, sunY, sunZ, illumination,
                        projection, settings, out);
                x += dirX * half * 2.0;
                y += dirY * half * 2.0;
                z += dirZ * half * 2.0;
            }
        }
    }

    /**
     * How far a piece of trail has wound itself into a coil, 0 to 1.
     *
     * Seen on trails that have already spread out a long way: inside the
     * diffuse band a stretch of it winds round its axis, irregularly, in turns
     * of different sizes, groups of them shifted and turned against the rest.
     * Rare, and on a stretch of a few kilometres rather than the whole trail,
     * fading in and out at its ends.
     */
    public static double coil(Flight flight, TrailPoint p) {
        long seed = flight.id;
        if (hash(0, seed, 90) >= COILING_SHARE) {
            return 0.0;
        }
        double centre = stretchCentre(flight);
        double half = stretchHalf(flight);
        double stretch = 1.0 - smoothstep(half * 0.5, half, Math.abs(p.emitTime - centre));
        // Once the trail has spread, until it starts to go.
        double when = smoothstep(0.25, 0.5, spread(p.age, p.life))
                * (1.0 - smoothstep(0.65, 0.9, p.life));
        return stretch * when;
    }

    /**
     * Where the coil passes for a given moment of emission, into {@code out}.
     *
     * Built to be uneven the way the photographs are: the pitch tightens
     * from one end of the stretch to the other; each turn has its own size,
     * some bulging to twice their neighbours; groups of turns are shifted and
     * tilted about the axis together, and each loop's plane is swung round on
     * its own, so some are seen open and some edge on. Everything is a
     * function of the moment of emission alone, so nothing moves from one
     * frame to the next but the trail itself.
     */
    private static void coilPoint(Trail trail, TrailPoint at, double emitTime, double coil,
                                  double wavelength, double turnSign, double sideSign,
                                  double forwardX, double forwardZ, double sideX, double sideZ,
                                  double[] out) {
        Flight flight = trail.flight;
        long seed = flight.id;
        double speed = Math.max(flight.groundSpeedMs, 1.0);
        double half = stretchHalf(flight) * speed;
        // Metres from the middle of the stretch, and the pitch changing
        // steadily along it, by up to half either way.
        double x = (emitTime - stretchCentre(flight)) * speed;
        double squeeze = 0.45 * (hash(0, seed, 104) * 2.0 - 1.0);
        double turns = x / wavelength * (1.0 - 0.5 * squeeze * x / half);
        turns += 0.15 * Noise.signed(turns / 2.3 + 41.0);
        long k = (long) Math.floor(turns);
        double within = smoothstep(0.0, 1.0, turns - k);

        double size = lerp(turnSize(k, seed), turnSize(k + 1, seed), within);
        double radius = 0.46 * wavelength * coil * size;
        double phase = 2.0 * Math.PI * turns * turnSign;
        double cos = Math.cos(phase);
        double sin = Math.sin(phase);
        // The vortices sink as the rings form, so each turn hangs lower and
        // rounder below the axis than it rises above it.
        double across = radius * cos;
        double down = radius * sin * (sin < 0.0 ? 1.6 : 0.6);

        // Each loop's plane swung round the vertical, so it shows open or edge on.
        double swing = lerp(turnSwing(k, seed), turnSwing(k + 1, seed), within)
                + 0.3 * Noise.signed(turns / 3.0 + 51.0);
        double alongOffset = across * Math.sin(swing);
        across *= Math.cos(swing);

        // Groups of a few turns tilted about the axis and shifted together.
        double tilt = 0.7 * Noise.signed(turns / 3.0 + 7.0 + seed % 89);
        double shiftSide = 0.55 * wavelength * Noise.signed(turns / 3.2 + 13.0);
        double shiftDown = 0.35 * wavelength * Noise.signed(turns / 3.8 + 29.0);
        double side = across * Math.cos(tilt) - down * Math.sin(tilt) + shiftSide;
        double up = across * Math.sin(tilt) + down * Math.cos(tilt) + shiftDown;

        // Centred in the spread band rather than on the old line.
        double spread = spread(at.age, at.life);
        double band = sideSign * 0.5 * spread * at.halfWidth;
        // Moved along the trail by the difference between this moment and the
        // sample it was interpolated at, so neighbouring points are apart.
        double along = (emitTime - at.emitTime) * speed + alongOffset;
        out[0] = at.x + sideX * (side + band) + forwardX * along;
        out[1] = at.y + up - 0.35 * spread * at.halfWidth;
        out[2] = at.z + sideZ * (side + band) + forwardZ * along;
    }

    /** How big one turn is against the rest: some bulge, some shrink. */
    private static double turnSize(long turn, long seed) {
        double h = hash(turn, seed, 105);
        return 0.7 + 0.5 * h + (hash(turn, seed, 106) < 0.15 ? 0.45 : 0.0);
    }

    /** How far one loop's plane is swung round, in radians. */
    private static double turnSwing(long turn, long seed) {
        return 0.55 * (hash(turn, seed, 107) * 2.0 - 1.0);
    }

    /** When the middle of a flight's coiled stretch was emitted. */
    private static double stretchCentre(Flight flight) {
        return flight.startTimeS + flight.durationS * (0.1 + 0.8 * hash(0, flight.id, 97));
    }

    /** Half the length of the coiled stretch, in seconds of flight: 3 to 9 km in all. */
    private static double stretchHalf(Flight flight) {
        return (1500.0 + 3000.0 * hash(0, flight.id, 98)) / Math.max(flight.groundSpeedMs, 1.0);
    }

    /**
     * The coil itself: a tube wound round the trail's axis, one turn per Crow
     * wavelength, built from lumpy sprites overlapping along it.
     *
     * The turns sit on a fine grid of emission times, so a given turn stays
     * with its piece of trail. Far away, where a turn is only a few pixels
     * across, every other point on the grid fades out, level by level, as the
     * sprites elsewhere do; close up there are sixteen to a turn.
     */
    private void coils(Trail trail, double newest, double oldest,
                       double forwardX, double forwardZ,
                       float red, float green, float blue, double soot,
                       double camX, double camY, double camZ,
                       double sunX, double sunY, double sunZ, double illumination,
                       SkyProjection projection, TrailSettings settings, MeshBuffer out) {
        List<TrailPoint> points = trail.points;
        long seed = trail.flight.id;
        double speed = Math.max(trail.flight.groundSpeedMs, 1.0);
        // About a Crow wavelength a turn, a little longer on some flights.
        // Fixed for the flight, so the turns stay put.
        double wavelength = settings.crowWavelengthWingspans * trail.flight.type.wingspanM
                * (1.0 + 0.4 * hash(0, seed, 99));
        double fine = wavelength / COIL_SAMPLES / speed;
        // Zero, negative or NaN spacing (a bad config) would walk for ever.
        if (!(fine > 1.0e-4)) {
            return;
        }
        double turnSign = hash(0, seed, 94) < 0.5 ? 1.0 : -1.0;
        // The same side the spreading goes to, so the coil sits in the band.
        double sideSign = ((seed * 0x9E3779B97F4A7C15L) & (1L << 33)) != 0 ? 1.0 : -1.0;
        double sideX = Math.cos(trail.flight.heading);
        double sideZ = Math.sin(trail.flight.heading);
        int segment = 0;

        // Only the coiled stretch: the grid is fine enough that walking the
        // whole trail on it took over a third of all the time spent on sprites.
        double middle = stretchCentre(trail.flight);
        double half = stretchHalf(trail.flight);
        double first = Math.min(newest, middle + half);
        double last = Math.max(oldest, middle - half);
        double emitTime = Math.floor(first / fine) * fine;
        while (emitTime > last) {
            while (segment + 2 < points.size() && points.get(segment + 1).emitTime > emitTime) {
                segment++;
            }
            interpolate(points.get(segment), points.get(segment + 1), emitTime, at);
            double coil = coil(trail.flight, at);
            double step = fine;

            if (coil > 0.01 && at.opacity > FAINT) {
                double distance = projection.project(at.x, at.y, at.z, camX, camY, camZ, centre);
                // How many sprites a turn needs to read as a curve here: one
                // every few pixels of its circumference, at most sixteen.
                double circumference = 2.0 * Math.PI * Math.max(0.4 * wavelength, at.halfWidth)
                        / Math.max(distance, 1.0) / settings.safePixelAngle();
                double wanted = Math.max(2.0, Math.min(COIL_SAMPLES, circumference / 6.0));
                double level = log2(COIL_SAMPLES / wanted);
                int whole = (int) level;
                step = fine * (1L << whole);

                long index = Math.round(emitTime / fine);
                int rank = index == 0 ? 63 : Long.numberOfTrailingZeros(index);
                double presence = 1.0 - smoothstep(rank, rank + 1.0, level);
                // A few sprites left out altogether: the tube is ragged, with gaps.
                boolean gap = hash(index, seed, 100) < 0.08;
                if (presence > 0.01 && !gap && SkyProjection.inView(at.x, at.y, at.z,
                        2.0 * wavelength + at.halfWidth, camX, camY, camZ, settings)) {
                    coilPoint(trail, at, emitTime, coil, wavelength, turnSign, sideSign,
                            forwardX, forwardZ, sideX, sideZ, a);
                    // Along the curve, measured rather than worked out, since
                    // every turn is bent its own way.
                    double ahead = fine * 0.5;
                    coilPoint(trail, at, emitTime + ahead, coil, wavelength, turnSign, sideSign,
                            forwardX, forwardZ, sideX, sideZ, b);
                    double tx = b[0] - a[0];
                    double ty = b[1] - a[1];
                    double tz = b[2] - a[2];
                    double tl = Math.sqrt(tx * tx + ty * ty + tz * tz);
                    if (tl > 1.0e-6) {
                        // A fat tube, a third to nearly half a turn across: on
                        // some flights the loops still show open, on others the
                        // turns pile into one lumpy band with loops hanging from
                        // it. Thicker and thinner along its length.
                        double thickness = wavelength * (0.36 + 0.1 * hash(0, seed, 108))
                                * (0.6 + 0.8 * hash(index, seed, 95));
                        double spacing = tl / ahead * fine * (1L << whole);
                        // Mostly granules, of three kinds; now and then a frayed
                        // wisp where the tube is coming apart.
                        int variant = hash(index, seed, 96) < 0.15
                                ? (int) (hash(index, seed, 101) * STREAK)
                                : GRANULES + (int) (hash(index, seed, 102) * GRANULE_KINDS);
                        float strength = (float) (0.55 + 0.6 * hash(index, seed, 103));
                        sprite(a[0], a[1], a[2], tx / tl, ty / tl, tz / tl,
                                Math.max(thickness * 1.3, spacing * 0.7), thickness,
                                variant, red, green, blue,
                                (float) (at.opacity * coil * presence * 0.7) * strength, soot,
                                camX, camY, camZ, sunX, sunY, sunZ, illumination,
                                projection, settings, out);
                    }
                }
            }

            double next = Math.floor(emitTime / step) * step;
            if (next >= emitTime) {
                next -= step;
            }
            emitTime = next;
        }
    }

    /**
     * One sprite, its long axis along a direction in the world and its face
     * turned to the camera. The texture runs along the axis in V, from the
     * start of the axis to its end, which is what lets a streak fade along its
     * fall.
     */
    private void sprite(double cx, double cy, double cz,
                        double axisX, double axisY, double axisZ,
                        double halfLength, double halfWidth, int variant,
                        float red, float green, float blue, float alpha, double soot,
                        double camX, double camY, double camZ,
                        double sunX, double sunY, double sunZ, double illumination,
                        SkyProjection projection, TrailSettings settings, MeshBuffer out) {
        if (alpha <= FAINT) {
            return;
        }
        double distance = projection.project(cx, cy, cz, camX, camY, camZ, centre);
        double size = Math.max(halfLength, halfWidth);
        if (distance < 1.0 || size < MIN_ANGULAR_HALF_SIZE * distance) {
            return;
        }
        double perRadius = 1.0 / projection.shellRadius;
        double viewX = centre[0] * perRadius;
        double viewY = centre[1] * perRadius;
        double viewZ = centre[2] * perRadius;
        if (viewX * settings.viewX + viewY * settings.viewY + viewZ * settings.viewZ
                < settings.viewCos - size / distance) {
            return;
        }
        double scale = projection.scaleFor(distance);

        double scatter = Scattering.brightness(viewX * sunX + viewY * sunY + viewZ * sunZ, soot, sideways);
        double glow = scatter * illumination;
        float cap = settings.alphaCap == settings.alphaCap ? (float) settings.alphaCap : 0.0f;
        float shown = Math.min(cap, clamp01f((float) (alpha * glow * SkyProjection.haze(distance))));
        if (shown <= FAINT) {
            return;
        }

        double d0 = projection.project(cx - axisX * halfLength, cy - axisY * halfLength,
                cz - axisZ * halfLength, camX, camY, camZ, a);
        double d1 = projection.project(cx + axisX * halfLength, cy + axisY * halfLength,
                cz + axisZ * halfLength, camX, camY, camZ, b);
        if (d0 < 1.0 || d1 < 1.0) {
            return;
        }

        double axX = b[0] - a[0];
        double axY = b[1] - a[1];
        double axZ = b[2] - a[2];
        double axLen = Math.sqrt(axX * axX + axY * axY + axZ * axZ);
        double minLen = halfWidth * scale * 0.5;
        if (axLen < minLen) {
            // Looking straight down the axis: it shows as a round puff, so give
            // it any length at all across the view and let the width match.
            double upX = Math.abs(viewY) < 0.9 ? 0.0 : 1.0;
            double upY = Math.abs(viewY) < 0.9 ? 1.0 : 0.0;
            axX = upY * viewZ;
            axY = -upX * viewZ;
            axZ = upX * viewY - upY * viewX;
            axLen = Math.sqrt(axX * axX + axY * axY + axZ * axZ);
            double half = halfWidth * scale;
            for (int i = 0; i < 3; i++) {
                double unit = (i == 0 ? axX : i == 1 ? axY : axZ) / axLen;
                a[i] = centre[i] - unit * half;
                b[i] = centre[i] + unit * half;
            }
            axX = b[0] - a[0];
            axY = b[1] - a[1];
            axZ = b[2] - a[2];
            axLen = Math.sqrt(axX * axX + axY * axY + axZ * axZ);
        }
        double perLength = 1.0 / axLen;
        axX *= perLength;
        axY *= perLength;
        axZ *= perLength;

        double sideX = axY * viewZ - axZ * viewY;
        double sideY = axZ * viewX - axX * viewZ;
        double sideZ = axX * viewY - axY * viewX;
        double sideLen = Math.sqrt(sideX * sideX + sideY * sideY + sideZ * sideZ);
        if (sideLen < 1.0e-6) {
            return;
        }
        double half = halfWidth * scale / sideLen;
        sideX *= half;
        sideY *= half;
        sideZ *= half;

        float shade = (float) Scattering.shade(scatter);
        set(v0, a, -sideX, -sideY, -sideZ);
        set(v1, a, sideX, sideY, sideZ);
        set(v2, b, sideX, sideY, sideZ);
        set(v3, b, -sideX, -sideY, -sideZ);
        // Textures are lit from their +U side; turn that side to the sky. U
        // runs from v0 to v1, which is along +side.
        boolean flip = sideY < 0.0;
        float u0 = (float) (flip ? variant + 1 : variant) / VARIANTS;
        float u1 = (float) (flip ? variant : variant + 1) / VARIANTS;
        out.quad(v0, v1, v2, v3, u0, u1, 0.0f, 1.0f,
                red * shade, green * shade, blue * shade, shown, shown);
    }

    /** The half-width alone, exactly as {@link #interpolate} gives it. */
    static double halfWidth(TrailPoint newer, TrailPoint older, double emitTime) {
        double span = newer.emitTime - older.emitTime;
        double t = span > 0.0 ? (newer.emitTime - emitTime) / span : 0.0;
        return lerp(newer.halfWidth, older.halfWidth, t);
    }

    /**
     * The trail between two samples, at a moment of emission between theirs: as
     * much of it as a sprite needs.
     */
    private static void interpolate(TrailPoint newer, TrailPoint older, double emitTime,
                                    TrailPoint into) {
        double span = newer.emitTime - older.emitTime;
        double t = span > 0.0 ? (newer.emitTime - emitTime) / span : 0.0;
        into.emitTime = emitTime;
        into.x = lerp(newer.x, older.x, t);
        into.y = lerp(newer.y, older.y, t);
        into.z = lerp(newer.z, older.z, t);
        into.age = lerp(newer.age, older.age, t);
        into.halfWidth = lerp(newer.halfWidth, older.halfWidth, t);
        into.opacity = lerp(newer.opacity, older.opacity, t);
        into.life = lerp(newer.life, older.life, t);
    }

    private static double fbm(double x, double phase, Noise.Track[] octaves) {
        return 0.6 * octaves[0].signed(x + phase) + 0.3 * octaves[1].signed(x * 2.3 + phase + 5.7)
                + 0.1 * octaves[2].signed(x * 5.1 + phase + 11.3);
    }

    /** 0 to 1, fixed for a sprite: which one, on which flight, which property. */
    private static double hash(long index, long seed, int property) {
        long h = index * 0x9E3779B97F4A7C15L ^ seed * 0xC2B2AE3D27D4EB4FL ^ property * 0x165667B19E3779F9L;
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        h ^= h >>> 31;
        return (h >>> 11) * 0x1.0p-53;
    }

    private static void set(float[] target, double[] base, double dx, double dy, double dz) {
        target[0] = (float) (base[0] + dx);
        target[1] = (float) (base[1] + dy);
        target[2] = (float) (base[2] + dz);
    }

    private static final double LN2 = Math.log(2.0);

    private static double log2(double x) {
        return Math.log(x) / LN2;
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    private static double clamp01(double v) {
        return v != v ? 0.0 : (v < 0.0 ? 0.0 : (v > 1.0 ? 1.0 : v));
    }

    private static float clamp01f(float v) {
        return v < 0.0f ? 0.0f : (v > 1.0f ? 1.0f : v);
    }

    private static double smoothstep(double edge0, double edge1, double x) {
        // Flat on either side, which is where most readings fall.
        if (x <= edge0) {
            return 0.0;
        }
        if (x >= edge1) {
            return 1.0;
        }
        double t = (x - edge0) / (edge1 - edge0);
        return t * t * (3.0 - 2.0 * t);
    }
}
