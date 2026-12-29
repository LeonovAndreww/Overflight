package dev.overflight.core.atmo;

/**
 * What light is falling on a trail, and what colour it is.
 *
 * The part that matters is geometric. A trail is ten kilometres up, so it sees
 * the sun for a while after the sun has set for whoever is standing underneath
 * it: the higher you are, the further round the earth you can see. That is why
 * contrails go on burning orange overhead once the ground has gone blue, and why
 * the highest ones are the last to go out.
 *
 * The colour follows from the same geometry. Light reaching a trail at that hour
 * has come the long way through the atmosphere, and what survives the trip is
 * the red end of it.
 */
public final class Illumination {

    /** Mean radius of the earth, metres. */
    public static final double EARTH_RADIUS_M = 6371000.0;

    /**
     * Colour of low sunlight once the blue has been scattered out of it.
     *
     * Warm cream rather than orange. Photographs of a contrail with the sun
     * actually on the horizon show it near white, sometimes faintly pink: it is
     * the sky that goes orange, not the ice. The earlier 255,122,61 was a
     * painted stripe of apricot across a blue sky.
     */
    private static final double SUNSET_GREEN = 0.88;
    private static final double SUNSET_BLUE = 0.78;

    /** Moonlight, which the eye reads as cooler than daylight. */
    private static final double MOON_RED = 0.82;
    private static final double MOON_GREEN = 0.88;
    private static final double MOON_BLUE = 1.0;

    /**
     * Where the cloud that rain falls from starts and where it has closed, in
     * metres: about FL65 and FL100. Its base is usually lower and its top far
     * higher, so what cruises is always above it.
     */
    private static final double OVERCAST_BASE_M = 2000.0;
    private static final double OVERCAST_CLOSED_M = 3000.0;

    private Illumination() {}

    /**
     * How much of something at this altitude shows from the ground, 1 all of it
     * and 0 nothing.
     *
     * Rain in Minecraft is an overcast sky: the game takes the sun, moon and
     * stars out of it by the strength of the rain. Whatever flies above the
     * cloud goes with them, and whatever flies below it stays.
     *
     * @param rainLevel 0 in clear weather, 1 in a downpour
     */
    public static double throughOvercast(double rainLevel, double altitudeM) {
        return 1.0 - clamp01(rainLevel) * smoothstep(OVERCAST_BASE_M, OVERCAST_CLOSED_M, altitudeM);
    }

    /**
     * How far below the observer's horizon the sun can be while still lighting
     * something at this altitude, in degrees.
     *
     * A little over three degrees at airliner cruise, which is a few minutes of
     * real evening and the reason the sky keeps its trails after sunset.
     */
    public static double shadowOffsetDegrees(double altitudeM) {
        double ratio = EARTH_RADIUS_M / (EARTH_RADIUS_M + Math.max(altitudeM, 0.0));
        return Math.toDegrees(Math.acos(Math.min(1.0, ratio)));
    }

    /**
     * The sun's elevation as the trail sees it: its elevation for the observer,
     * raised by however far the trail can see past the horizon.
     */
    public static double effectiveElevationDegrees(double sunElevationDeg, double altitudeM) {
        return sunElevationDeg + shadowOffsetDegrees(altitudeM);
    }

    /**
     * 0 once the trail is in the earth's shadow, 1 in open sun, with the edge
     * softened because the terminator is not a line and the sun is not a point.
     */
    public static double sunlight(double effectiveElevationDeg) {
        return smoothstep(-2.0, 2.5, effectiveElevationDeg);
    }

    /**
     * How far the light has reddened, 0 white to 1 fully sunset-coloured.
     *
     * Rises as the sun drops because its light is crossing more and more
     * atmosphere; by the time the trail is only just still lit, nothing but the
     * red end is getting through.
     */
    public static double warmth(double effectiveElevationDeg) {
        // Wide, because the old window was nine degrees and Minecraft crosses
        // that in twenty seconds: trails went white, hard orange and white again
        // while the sun was still above the horizon. The reddening now starts
        // while the sun is high and is never more than a warm tint.
        return 1.0 - smoothstep(-2.0, 22.0, effectiveElevationDeg);
    }

    /**
     * The colour of the light on a trail, written into {@code out} as red, green
     * and blue.
     *
     * @param sunlight how much of the light is the sun's rather than the moon's
     */
    public static void tint(double sunlight, double warmth, double[] out) {
        double sunR = 1.0;
        double sunG = 1.0 - (1.0 - SUNSET_GREEN) * warmth;
        double sunB = 1.0 - (1.0 - SUNSET_BLUE) * warmth;

        double blend = clamp01(sunlight);
        out[0] = MOON_RED + (sunR - MOON_RED) * blend;
        out[1] = MOON_GREEN + (sunG - MOON_GREEN) * blend;
        out[2] = MOON_BLUE + (sunB - MOON_BLUE) * blend;
    }

    /**
     * The colour of the light on a trail, from the colours the game itself is
     * painting the sky with, written into {@code out} as red, green and blue.
     *
     * The trail then reddens and pinks exactly when and as much as the sky
     * around it does, rather than by a model of the sun of its own that never
     * quite agreed with the game's: the lit side takes the sun's light,
     * coloured by the game's sunrise and sunset glow in the strength the game
     * gives it; the side in the earth's shadow takes the sky's own light.
     *
     * The glow comes up while the sun is still well above the horizon, and the
     * ice does not take it in full until the sun has gone down for whoever is
     * watching: at ten kilometres it stands some three degrees higher, over most
     * of the air that would redden it.
     *
     * @param effectiveElevationDeg the sun's elevation as the trail sees it; see
     *                   {@link #effectiveElevationDegrees}
     * @param sunrise    the game's sunrise and sunset colour, ARGB, its alpha
     *                   how strong the glow is
     * @param sky        the game's sky colour, RGB
     * @param skyLight   the game's sky light colour, RGB, dim and blue by night
     */
    public static void tintFromSky(double effectiveElevationDeg, int sunrise, int sky,
                                   int skyLight, double[] out) {
        double low = 1.0 - smoothstep(-1.0, 8.0, effectiveElevationDeg);
        double glow = ((sunrise >>> 24) & 0xFF) / 255.0 * (0.3 + 0.6 * low);
        double sunR = 1.0 + (channel(sunrise, 16) - 1.0) * glow;
        double sunG = 1.0 + (channel(sunrise, 8) - 1.0) * glow;
        double sunB = 1.0 + (channel(sunrise, 0) - 1.0) * glow;

        // Shadowed ice is lit by the sky: half its light, half its colour
        // washed towards white, since ice scatters what falls on it.
        double ambR = 0.5 * channel(skyLight, 16) + 0.25 * (channel(sky, 16) + 1.0);
        double ambG = 0.5 * channel(skyLight, 8) + 0.25 * (channel(sky, 8) + 1.0);
        double ambB = 0.5 * channel(skyLight, 0) + 0.25 * (channel(sky, 0) + 1.0);

        // The game's night light is a saturated blue-violet, and ice lit by it
        // came out purple. Moonlit ice reads as a cool grey, so the shadowed
        // side keeps its brightness but most of its colour is pulled to the
        // moon's tint. Brightness is left alone: darkening the RGB would draw
        // the trail darker than the sky behind it.
        double lum = 0.2126 * ambR + 0.7152 * ambG + 0.0722 * ambB;
        double keep = 0.3;
        ambR = lum * MOON_RED + (ambR - lum * MOON_RED) * keep;
        ambG = lum * MOON_GREEN + (ambG - lum * MOON_GREEN) * keep;
        ambB = lum * MOON_BLUE + (ambB - lum * MOON_BLUE) * keep;

        double blend = sunlight(effectiveElevationDeg);
        out[0] = ambR + (sunR - ambR) * blend;
        out[1] = ambG + (sunG - ambG) * blend;
        out[2] = ambB + (sunB - ambB) * blend;
    }

    /**
     * Prepares the colour of the light for a shader pack.
     *
     * A pack brings colours to its own linear scale by a power of 1.5 to 2.2.
     * White stays white, but the dim grey of a trail by night is taken down to
     * nothing, and it was lost among the stars. The square root undoes that for
     * the side in the earth's shadow; what the sun lights is left as it is.
     *
     * @param sunlight how much sun is on the trail; see {@link #sunlight}
     * @param tint     the light's colour, changed in place
     */
    public static void liftShade(double sunlight, double[] tint) {
        double power = 0.5 + 0.5 * clamp01(sunlight);
        for (int i = 0; i < 3; i++) {
            tint[i] = Math.pow(clamp01(tint[i]), power);
        }
    }

    /**
     * How strong a trail is by night under a shader pack, from how strong it is
     * without one. A pack's night sky is a good deal lighter than the game's
     * black one, and the same trail does not stand out against it.
     */
    public static double nightUnderPack(double plain) {
        return clamp01(plain * 2.0);
    }

    /**
     * The most opacity a trail may carry between night and day, going over from
     * one to the other with the sunlight on it.
     */
    public static double alphaCap(double sunlight, double night, double day) {
        return night + (day - night) * clamp01(sunlight);
    }

    private static double channel(int argb, int shift) {
        return ((argb >>> shift) & 0xFF) / 255.0;
    }

    /**
     * Where the sun stands, from the game's own angle for it.
     *
     * The game does not move the sun evenly: it is still twelve degrees up at
     * 12000 ticks and sets at about 12790. An angle worked out from the time of
     * day puts it below the horizon while it is in plain view above it, so the
     * angle has to be the one the sun is drawn at.
     *
     * @param fromNoon        radians past the top of the sky, growing westward
     * @param rotationDegrees the tilt of its path; see {@link #rotateSunPath}
     */
    public static void sunDirection(double fromNoon, double rotationDegrees, double[] out) {
        rotateSunPath(-Math.sin(fromNoon), Math.cos(fromNoon), rotationDegrees, out);
    }

    /**
     * Tilts a sun direction the way a shader pack tilts the sun's path.
     *
     * Minecraft runs the sun straight overhead: it rises due east, crosses the
     * zenith and sets due west. Packs commonly rotate that track so it leans to
     * one side, the way the sun does anywhere but the equator, and a pack's
     * setting of -40 puts the noon sun at fifty degrees rather than ninety.
     *
     * The rotation is about the east-west line, which is the one that keeps
     * sunrise and sunset where they were and only lowers what happens between
     * them.
     *
     * @param sunX,sunY the untilted direction, as Minecraft has it
     * @param out       receives the tilted direction
     */
    public static void rotateSunPath(double sunX, double sunY, double rotationDegrees,
                                     double[] out) {
        double angle = Math.toRadians(rotationDegrees);
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);

        out[0] = sunX;
        out[1] = sunY * cos;
        out[2] = sunY * sin;
    }

    private static double smoothstep(double edge0, double edge1, double x) {
        double t = clamp01((x - edge0) / (edge1 - edge0));
        return t * t * (3.0 - 2.0 * t);
    }

    private static double clamp01(double value) {
        // NaN (a degenerate sun direction) falls to 0 rather than poisoning every colour.
        return value > 0.0 ? (value < 1.0 ? value : 1.0) : 0.0;
    }
}
