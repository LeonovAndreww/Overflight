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

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Whatever the camera, sun and time, no vertex may come out NaN or infinite. */
class MeshFiniteFuzzTest {

    private static void assertFinite(float[] a, int n, String what) {
        for (int i = 0; i < n; i++) {
            assertTrue(Float.isFinite(a[i]), what + "[" + i + "]=" + a[i]);
        }
    }

    @Test
    @DisplayName("trail ribbons and sprites stay finite over random cameras, suns and times")
    void finiteEverywhere() {
        Random r = new Random(12345);
        TrailSampler sampler = new TrailSampler();
        TrailMeshBuilder ribbons = new TrailMeshBuilder();
        TrailPuffBuilder puffs = new TrailPuffBuilder();
        SkyProjection projection = new SkyProjection(512.0);
        TrailSettings settings = new TrailSettings();
        String[] ids = {"airliner_widebody", "airliner_narrowbody"};
        for (int n = 0; n < 60; n++) {
            AircraftType type = AircraftCatalog.defaults().byId(ids[n % 2]);
            double alt = Isa.flightLevelToMetres(250 + r.nextInt(200));
            double speed = type.trueAirspeed(Isa.temperature(alt));
            Flight f = new Flight(n, type, (r.nextDouble() - 0.5) * 4e5, (r.nextDouble() - 0.5) * 4e5,
                    r.nextDouble() * 6.28, alt, speed, 0.0, 3600.0, 0, 1);
            double t = r.nextDouble() * 3600.0;
            Trail trail = sampler.sample(f, t, true, true, settings);
            double sx = r.nextGaussian(), sy = r.nextGaussian(), sz = r.nextGaussian();
            if (n % 10 == 0) { sx = 0; sy = 0; sz = 0; }
            double cx = (r.nextDouble() - 0.5) * 1e5, cy = r.nextDouble() * 300, cz = (r.nextDouble() - 0.5) * 1e5;
            MeshBuffer a = new MeshBuffer();
            MeshBuffer b = new MeshBuffer();
            ribbons.build(trail, cx, cy, cz, sx, sy, sz, r.nextDouble(), projection, settings, a);
            puffs.build(trail, cx, cy, cz, sx, sy, sz, r.nextDouble(), 1.0, 1.0, 1.0, projection, settings, b);
            assertFinite(a.positions(), a.vertexCount() * 3, "ribbon pos");
            assertFinite(a.colours(), a.vertexCount() * 4, "ribbon col");
            assertFinite(b.positions(), b.vertexCount() * 3, "puff pos");
            assertFinite(b.colours(), b.vertexCount() * 4, "puff col");
        }
    }
}
