package dev.overflight.core.render;

import dev.overflight.core.atmo.Isa;
import dev.overflight.core.traffic.AircraftCatalog;
import dev.overflight.core.traffic.AircraftType;
import dev.overflight.core.traffic.Flight;
import dev.overflight.core.trail.Trail;
import dev.overflight.core.trail.TrailSampler;
import dev.overflight.core.trail.TrailSettings;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Every trail setting, one at a time, set to something a hand-edited config could
 * hold. Whatever the picture looks like, sampling and meshing must return.
 */
class HostileSettingsTest {

    private static final double[] BAD_DOUBLES = {
            Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 0.0, -1.0, 1e-9, 1e12};
    private static final int[] BAD_INTS = {Integer.MIN_VALUE, -5, 0, 1, 2, 1_000_000};

    @Test
    @DisplayName("sampling and meshing end for any single hostile setting")
    void everyHostileSettingTerminates() throws Exception {
        AircraftType type = AircraftCatalog.defaults().byId("airliner_widebody");
        double altitude = Isa.flightLevelToMetres(350);
        double speed = type.trueAirspeed(Isa.temperature(altitude));
        Flight flight = new Flight(7L, type, -200000.0, 0.0, Math.toRadians(90.0), altitude, speed,
                0.0, 3600.0, 0, 1);
        SkyProjection projection = new SkyProjection(512.0);

        for (Field field : TrailSettings.class.getFields()) {
            if (field.getType() == double.class) {
                for (double bad : BAD_DOUBLES) {
                    TrailSettings settings = new TrailSettings();
                    field.setDouble(settings, bad);
                    run(flight, settings, projection, field.getName() + "=" + bad);
                }
            } else if (field.getType() == int.class) {
                for (int bad : BAD_INTS) {
                    TrailSettings settings = new TrailSettings();
                    field.setInt(settings, bad);
                    run(flight, settings, projection, field.getName() + "=" + bad);
                }
            }
        }
        assertTrue(BAD.isEmpty(), BAD.toString());
    }

    private static final java.util.Set<String> BAD = new java.util.TreeSet<>();

    private static void assertFinite(MeshBuffer mesh, String label) {
        for (int i = 0; i < mesh.quadCount() * 12; i++) {
            if (!Float.isFinite(mesh.positions()[i])) { BAD.add(label + " position"); break; }
        }
        for (int i = 0; i < mesh.quadCount() * 16; i++) {
            if (!Float.isFinite(mesh.colours()[i])) { BAD.add(label + " colour"); break; }
        }
    }

    private static void run(Flight flight, TrailSettings settings, SkyProjection projection,
                            String label) {
        assertTimeoutPreemptively(Duration.ofSeconds(20), () -> {
            for (double time : new double[] {600.0, 1800.0}) {
                Trail trail = new TrailSampler().sample(flight, time, true, true, settings);
                MeshBuffer mesh = new MeshBuffer();
                new TrailPuffBuilder().build(trail, 0, 64, 0, 0.3, 0.8, 0.5, 1.0, 1.0, 1.0, 1.0,
                        projection, settings, mesh);
                assertFinite(mesh, label);
            }
        }, label);
    }
}
