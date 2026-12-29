package dev.overflight.core.atmo;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Why contrails are still burning overhead after the ground has gone dark.
 *
 * The effect is geometric and worth getting right rather than approximating:
 * from ten kilometres up you can see further round the earth, so the sun sets
 * later there. It is the reason an evening sky keeps its trails, and the reason
 * the highest ones are the last to go out.
 */
class IlluminationTest {

    @Test
    @DisplayName("standing on the ground, the sun sets when it sets")
    void noOffsetAtSeaLevel() {
        assertEquals(0.0, Illumination.shadowOffsetDegrees(0.0), 1.0e-9);
    }

    @Test
    @DisplayName("at airliner cruise the sun is visible three degrees further down")
    void offsetAtCruise() {
        // acos(R / (R + 10668 m)) for a 6371 km earth.
        assertEquals(3.32, Illumination.shadowOffsetDegrees(Isa.flightLevelToMetres(350)), 0.05);
    }

    @Test
    @DisplayName("higher stays lit longer, without exception")
    void higherSeesFurther() {
        double previous = -1.0;
        for (int flightLevel = 0; flightLevel <= 700; flightLevel += 50) {
            double offset = Illumination.shadowOffsetDegrees(
                    Isa.flightLevelToMetres(flightLevel));
            assertTrue(offset > previous,
                    "FL" + flightLevel + " should see further than the level below");
            previous = offset;
        }
    }

    @Test
    @DisplayName("after sunset the high trails are lit and the low ones are not")
    void theSkyEmptiesFromTheBottom() {
        // The sun two and a half degrees below the observer's horizon: gone from
        // the ground, still up as far as the traffic is concerned.
        double sunElevation = -2.5;

        double high = Illumination.sunlight(Illumination.effectiveElevationDegrees(
                sunElevation, Isa.flightLevelToMetres(410)));
        double cruise = Illumination.sunlight(Illumination.effectiveElevationDegrees(
                sunElevation, Isa.flightLevelToMetres(350)));
        double low = Illumination.sunlight(Illumination.effectiveElevationDegrees(
                sunElevation, Isa.flightLevelToMetres(150)));
        double ground = Illumination.sunlight(
                Illumination.effectiveElevationDegrees(sunElevation, 0.0));

        assertTrue(high > 0.0, "a trail at FL410 should still be in sunlight");
        assertTrue(high > cruise, "and brighter than one below it");
        assertTrue(cruise > low, "which is in turn brighter than one lower still");
        assertEquals(0.0, ground, 1.0e-9,
                "while the observer underneath has lost the sun entirely");
    }

    @Test
    @DisplayName("full daylight is full daylight")
    void middayIsUnshaded() {
        assertEquals(1.0, Illumination.sunlight(
                Illumination.effectiveElevationDegrees(45.0, Isa.flightLevelToMetres(350))),
                1.0e-9);
    }

    @Test
    @DisplayName("deep night lights nothing")
    void nightIsNight() {
        assertEquals(0.0, Illumination.sunlight(
                Illumination.effectiveElevationDegrees(-30.0, Isa.flightLevelToMetres(410))),
                1.0e-9);
    }

    @Test
    @DisplayName("the light reddens as the sun drops and is white overhead")
    void warmthFollowsTheSun() {
        assertEquals(0.0, Illumination.warmth(30.0), 1.0e-9);
        assertTrue(Illumination.warmth(3.0) > Illumination.warmth(8.0));
        assertTrue(Illumination.warmth(0.0) > Illumination.warmth(3.0));
        assertEquals(1.0, Illumination.warmth(-2.0), 1.0e-9);
    }

    @Test
    @DisplayName("midday is white, sunset is orange, and the shadow is moonlit")
    void colours() {
        double[] tint = new double[3];

        Illumination.tint(1.0, Illumination.warmth(40.0), tint);
        assertEquals(1.0, tint[0], 1.0e-6);
        assertEquals(1.0, tint[1], 1.0e-6);
        assertEquals(1.0, tint[2], 1.0e-6);

        Illumination.tint(1.0, Illumination.warmth(-0.5), tint);
        assertTrue(tint[0] > tint[1] && tint[1] > tint[2],
                "low sunlight should run red through orange, got "
                        + tint[0] + "/" + tint[1] + "/" + tint[2]);

        Illumination.tint(0.0, 1.0, tint);
        assertTrue(tint[2] > tint[0], "moonlight should read cooler than daylight");
    }

    @Test
    @DisplayName("an untilted path is Minecraft's own")
    void noRotationChangesNothing() {
        double[] sun = new double[3];
        Illumination.rotateSunPath(0.3, 0.954, 0.0, sun);

        assertEquals(0.3, sun[0], 1.0e-12);
        assertEquals(0.954, sun[1], 1.0e-12);
        assertEquals(0.0, sun[2], 1.0e-12);
    }

    @Test
    @DisplayName("a pack tilting by forty degrees drops the noon sun to fifty")
    void tiltLowersMidday() {
        double[] sun = new double[3];
        // Minecraft's midday: straight up.
        Illumination.rotateSunPath(0.0, 1.0, -40.0, sun);

        double elevation = Math.toDegrees(Math.asin(sun[1]));
        assertEquals(50.0, elevation, 0.01,
                "Complementary Unbound's default should put noon at fifty degrees");
        assertTrue(sun[2] < 0.0, "and swing it to one side rather than leaving it overhead");
    }

    @Test
    @DisplayName("sunrise and sunset stay where they were, whatever the tilt")
    void tiltKeepsTheHorizonCrossings() {
        double[] sun = new double[3];
        for (double rotation : new double[]{-60.0, -40.0, 0.0, 25.0, 60.0}) {
            // The moment the sun is on the horizon in the east.
            Illumination.rotateSunPath(1.0, 0.0, rotation, sun);
            assertEquals(1.0, sun[0], 1.0e-12);
            assertEquals(0.0, sun[1], 1.0e-12, "tilt at " + rotation + " moved sunrise");
            assertEquals(0.0, sun[2], 1.0e-12);
        }
    }

    @Test
    @DisplayName("tilting turns the sun without stretching it")
    void tiltPreservesLength() {
        double[] sun = new double[3];
        for (double angle = 0.0; angle < 6.283; angle += 0.2) {
            Illumination.rotateSunPath(Math.cos(angle), Math.sin(angle), -40.0, sun);
            double length = Math.sqrt(sun[0] * sun[0] + sun[1] * sun[1] + sun[2] * sun[2]);
            assertEquals(1.0, length, 1.0e-9);
        }
    }

    @Test
    @DisplayName("the colour moves smoothly, with no step anywhere")
    void noSuddenChanges() {
        double[] tint = new double[3];
        double[] previous = null;

        for (double elevation = 20.0; elevation > -8.0; elevation -= 0.1) {
            double sunlit = Illumination.sunlight(elevation);
            Illumination.tint(sunlit, Illumination.warmth(elevation), tint);
            if (previous != null) {
                for (int channel = 0; channel < 3; channel++) {
                    assertTrue(Math.abs(tint[channel] - previous[channel]) < 0.05,
                            "colour jumped at " + elevation + " degrees");
                }
            }
            previous = tint.clone();
        }
    }

    @Test
    @DisplayName("night ice is a cool grey, not violet, and never darker than the sky")
    void nightTintIsNeutral() {
        double[] out = new double[3];
        // A saturated blue-violet night light over a near-black sky, no glow.
        Illumination.tintFromSky(-30.0, 0x00000000, 0xFF050510, 0xFF5050FF, out);
        double spread = out[2] - out[0];
        assertTrue(spread > 0.0, "still cool: blue above red");
        assertTrue(spread < 0.2, "but not violet, spread " + spread);
        assertTrue(out[1] > out[0] - 0.05, "green not pushed below red, so no purple");
        double lum = 0.2126 * out[0] + 0.7152 * out[1] + 0.0722 * out[2];
        assertTrue(lum > 0.25, "brightness kept, got " + lum);
    }

    @Test
    @DisplayName("full sun is untouched by the night neutralising")
    void sunlitTintUnchanged() {
        double[] out = new double[3];
        Illumination.tintFromSky(45.0, 0x00000000, 0xFF78A7FF, 0xFFFFFFFF, out);
        assertEquals(1.0, out[0], 1.0e-9);
        assertEquals(1.0, out[1], 1.0e-9);
        assertEquals(1.0, out[2], 1.0e-9);
    }

    @Test
    @DisplayName("a shader pack gets the night colour brighter and the sunlit one unchanged")
    void shadeIsLiftedForPacks() {
        double[] sunlit = {1.0, 0.8, 0.6};
        Illumination.liftShade(1.0, sunlit);
        assertEquals(0.8, sunlit[1], 1.0e-12);
        assertEquals(0.6, sunlit[2], 1.0e-12);

        double[] night = {0.25, 0.26, 0.29};
        Illumination.liftShade(0.0, night);
        assertEquals(0.5, night[0], 1.0e-12);
        assertTrue(night[2] > night[1] && night[1] > night[0], "still cool");

        assertEquals(0.2, Illumination.nightUnderPack(0.1), 1.0e-12);
        assertEquals(1.0, Illumination.nightUnderPack(0.7));

        double[] broken = {Double.NaN, -1.0, 2.0};
        Illumination.liftShade(Double.NaN, broken);
        assertEquals(0.0, broken[0]);
        assertEquals(0.0, broken[1]);
        assertEquals(1.0, broken[2]);
    }

    /** The angle the game draws the sun at, in turns past noon; the same on every version. */
    private static double gameSunTurns(double dayTime) {
        double day = dayTime / 24000.0 - 0.25;
        day -= Math.floor(day);
        return (day * 2.0 + 0.5 - Math.cos(day * Math.PI) / 2.0) / 3.0;
    }

    private static double gameSunElevation(double dayTime) {
        double[] sun = new double[3];
        Illumination.sunDirection(gameSunTurns(dayTime) * 2.0 * Math.PI, 0.0, sun);
        return Math.toDegrees(Math.asin(sun[1]));
    }

    @Test
    @DisplayName("the sun rises in the east, stands overhead at noon and sets in the west")
    void sunDirectionFollowsTheGame() {
        double[] sun = new double[3];
        Illumination.sunDirection(0.0, 0.0, sun);
        assertEquals(1.0, sun[1], 1.0e-12);
        Illumination.sunDirection(Math.PI / 2.0, 0.0, sun);
        assertEquals(-1.0, sun[0], 1.0e-12);
        Illumination.sunDirection(-Math.PI / 2.0, 0.0, sun);
        assertEquals(1.0, sun[0], 1.0e-12);
    }

    @Test
    @DisplayName("a cruising trail stays in the sun for as long as the sun is in view")
    void trailsKeepTheSunUntilItSets() {
        double cruise = Isa.flightLevelToMetres(350);
        for (double t = 6000.0; t <= 12780.0; t += 20.0) {
            double elevation = gameSunElevation(t);
            assertTrue(elevation > 0.0, "the sun is up at " + t);
            assertEquals(1.0, Illumination.sunlight(
                    Illumination.effectiveElevationDegrees(elevation, cruise)), 1.0e-9, "at " + t);
        }
        assertEquals(0.0, Illumination.sunlight(
                Illumination.effectiveElevationDegrees(gameSunElevation(13200.0), cruise)), 1.0e-9);
    }

    @Test
    @DisplayName("a trail is all but white under a high sun, and orange only as the sun sets")
    void sunsetColoursWaitForTheSun() {
        double cruise = Isa.flightLevelToMetres(350);
        double[] out = new double[3];
        // The glow and the sky of 26.2 at 12000, 12500 and 12841 ticks.
        Illumination.tintFromSky(Illumination.effectiveElevationDegrees(
                gameSunElevation(12000.0), cruise), 0x71EE9C33, 0xFF6F9BED, 0xFFB7CDF6, out);
        assertTrue(out[2] > 0.85, "near white with the sun at twelve degrees, blue " + out[2]);
        Illumination.tintFromSky(Illumination.effectiveElevationDegrees(
                gameSunElevation(12500.0), cruise), 0xE7E07333, 0xFF4F6EA8, 0xFFA7B6D3, out);
        double early = out[0] - out[2];
        assertTrue(early > 0.1 && early < 0.3, "warm with the sun low, " + early);
        Illumination.tintFromSky(Illumination.effectiveElevationDegrees(
                gameSunElevation(12841.0), cruise), 0xFED75C33, 0xFF374E76, 0xFF9BA6BA, out);
        assertTrue(out[0] - out[2] > 0.35, "orange as it goes down, " + (out[0] - out[2]));
    }

    @Test
    @DisplayName("the opacity a trail may carry goes over from day to night without a step")
    void alphaCapIsContinuous() {
        assertEquals(0.10, Illumination.alphaCap(0.0, 0.10, 0.45), 1.0e-12);
        assertEquals(0.45, Illumination.alphaCap(1.0, 0.10, 0.45), 1.0e-12);
        double previous = 0.10;
        for (double sunlight = 0.0; sunlight <= 1.0; sunlight += 0.01) {
            double cap = Illumination.alphaCap(sunlight, 0.10, 0.45);
            assertTrue(cap >= previous && cap - previous < 0.01);
            previous = cap;
        }
        assertEquals(0.10, Illumination.alphaCap(Double.NaN, 0.10, 0.45), 1.0e-12);
    }

    @Test
    @DisplayName("a NaN sun elevation gives finite light and colour")
    void nanElevationStaysFinite() {
        double[] out = new double[3];
        double sun = Illumination.sunlight(Double.NaN);
        double warm = Illumination.warmth(Double.NaN);
        Illumination.tint(sun, warm, out);
        for (double c : out) {
            assertTrue(Double.isFinite(c), "tint channel " + c);
        }
        Illumination.tintFromSky(Double.NaN, 0x80FF8040, 0xFF78A7FF, 0xFFFFFFFF, out);
        for (double c : out) {
            assertTrue(Double.isFinite(c), "tintFromSky channel " + c);
        }
    }

    @Test
    @DisplayName("rain hides what cruises above the cloud, by its strength, and not what flies low")
    void rainIsOvercast() {
        double cruise = Isa.flightLevelToMetres(350);
        double low = Isa.flightLevelToMetres(60);
        assertEquals(1.0, Illumination.throughOvercast(0.0, cruise));
        assertEquals(0.75, Illumination.throughOvercast(0.25, cruise), 1.0e-9);
        assertEquals(0.0, Illumination.throughOvercast(1.0, cruise));
        assertEquals(1.0, Illumination.throughOvercast(1.0, low));
        assertEquals(1.0, Illumination.throughOvercast(Double.NaN, cruise));
        double between = Illumination.throughOvercast(1.0, Isa.flightLevelToMetres(80));
        assertTrue(between > 0.0 && between < 1.0);
    }
}
