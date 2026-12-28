package dev.overflight.core.render;

import dev.overflight.core.atmo.Isa;
import dev.overflight.core.traffic.AircraftCatalog;
import dev.overflight.core.traffic.AircraftType;
import dev.overflight.core.traffic.Flight;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The aircraft silhouette and its night lights: when they are drawn and how they fade. */
class AircraftMeshBuilderTest {

    private static final double START = 0.0;
    private static final double DURATION = 3600.0;

    /** Flies east from 200 km west of the origin, so at t=600 it is about 50 km away. */
    private static Flight flight() {
        return flightFrom(-200000.0);
    }

    private static Flight flightFrom(double startX) {
        AircraftType type = AircraftCatalog.defaults().byId("airliner_widebody");
        double altitude = Isa.flightLevelToMetres(350);
        double speed = type.trueAirspeed(Isa.temperature(altitude));
        return new Flight(7L, type, startX, 0.0, Math.toRadians(90.0), altitude, speed,
                START, DURATION, 0, 1);
    }

    private static MeshBuffer build(Flight f, double timeS, double camX, double daylight) {
        return build(f, timeS, camX, daylight, 1.0);
    }

    private static MeshBuffer build(Flight f, double timeS, double camX, double daylight,
                                    double visibility) {
        MeshBuffer out = new MeshBuffer();
        new AircraftMeshBuilder().build(f, timeS, camX, 64, 0, 0.3, 0.8, 0.5, daylight, visibility,
                new SkyProjection(512.0), out);
        return out;
    }

    private static float maxAlpha(MeshBuffer m) {
        float max = 0;
        for (int i = 0; i < m.vertexCount(); i++) {
            max = Math.max(max, m.colours()[i * 4 + 3]);
        }
        return max;
    }

    @Test
    @DisplayName("by day the aircraft is hull, wing and tailplane, with no lights")
    void dayIsThreeQuads() {
        assertEquals(3, build(flight(), 600.0, 0.0, 1.0).quadCount());
    }

    @Test
    @DisplayName("at night the wingtip lights are added")
    void nightAddsLights() {
        assertTrue(build(flight(), 600.0, 0.0, 0.0).quadCount() >= 5);
    }

    @Test
    @DisplayName("the aircraft and its lights fade with the visibility and are gone at zero")
    void fadesWithVisibility() {
        for (double daylight : new double[] {1.0, 0.0}) {
            MeshBuffer plain = build(flight(), 600.0, 0.0, daylight);
            MeshBuffer half = build(flight(), 600.0, 0.0, daylight, 0.5);
            assertEquals(maxAlpha(plain) * 0.5f, maxAlpha(half), 1.0e-6f);
            assertEquals(0, build(flight(), 600.0, 0.0, daylight, 0.0).quadCount());
            assertEquals(0, build(flight(), 600.0, 0.0, daylight, Double.NaN).quadCount());
        }
    }

    @Test
    @DisplayName("nothing is drawn before take-off, after landing or out of range")
    void outsideWindowOrRange() {
        Flight f = flight();
        assertEquals(0, build(f, START - 10.0, 0.0, 1.0).quadCount());
        assertEquals(0, build(f, START + DURATION + 10.0, 0.0, 1.0).quadCount());
        // Camera 400 km east: the aircraft is far beyond the 120 km cut.
        assertEquals(0, build(f, 600.0, 400000.0, 1.0).quadCount());
    }

    @Test
    @DisplayName("the aircraft fades in over the start of its leg and is solid after")
    void fadesIn() {
        Flight f = flightFrom(-20000.0); // in range from the first second
        float early = maxAlpha(build(f, START + 1.0, 0.0, 1.0));
        float later = maxAlpha(build(f, START + 100.0, 0.0, 1.0));
        assertTrue(early < later, "alpha rises with presence");
        assertEquals(1.0f, later, 1.0e-4f);
    }

    @Test
    @DisplayName("every vertex is finite, including with the camera on the aircraft's line")
    void finiteOutput() {
        for (double cam : new double[] {0.0, -50000.0, -49999.0}) {
            MeshBuffer m = build(flight(), 600.0, cam, 0.2);
            for (int i = 0; i < m.vertexCount() * 3; i++) {
                assertTrue(Float.isFinite(m.positions()[i]));
            }
            for (int i = 0; i < m.vertexCount() * 4; i++) {
                assertTrue(Float.isFinite(m.colours()[i]));
            }
        }
    }

    @Test
    @DisplayName("a NaN camera or time draws nothing")
    void nanInputsDrawNothing() {
        assertEquals(0, build(flight(), 600.0, Double.NaN, 1.0).quadCount());
        assertEquals(0, build(flight(), Double.NaN, 0.0, 1.0).quadCount());
    }
}
