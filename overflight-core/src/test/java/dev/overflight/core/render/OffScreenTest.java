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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Leaving out what the camera cannot see must not change anything it can. */
class OffScreenTest {

    @Test
    @DisplayName("ribbon: only quads wholly outside the view are left out, and the rest are the same quads")
    void ribbon() {
        onlyUnseenQuadsAreLeftOut(false);
    }

    @Test
    @DisplayName("sprites: none centred in the view is left out, and the rest are the same quads")
    void sprites() {
        onlyUnseenQuadsAreLeftOut(true);
    }

    private static void onlyUnseenQuadsAreLeftOut(boolean sprites) {
        Random random = new Random(5L);
        List<AircraftType> types = AircraftCatalog.defaults().types();
        int full = 0;
        int seen = 0;
        for (int round = 0; round < 400; round++) {
            AircraftType type = types.get(random.nextInt(types.size()));
            double altitude = Isa.flightLevelToMetres(200 + random.nextInt(250));
            Flight flight = new Flight(random.nextLong(), type, (random.nextDouble() - 0.5) * 300000.0,
                    (random.nextDouble() - 0.5) * 300000.0, random.nextDouble() * 6.28, altitude,
                    type.trueAirspeed(Isa.temperature(altitude)), 0.0, 3600.0, 0, 1);
            TrailSettings settings = new TrailSettings();
            settings.fibres = 1 + random.nextInt(5);
            settings.spreadRateMPerSec = random.nextDouble() * 4.0;
            settings.maxHalfWidthM = 6000.0;
            settings.pixelAngle = 0.0005 + random.nextDouble() * 0.003;
            Trail trail = new TrailSampler().sample(flight, 300.0 + random.nextInt(3300), true, true, settings);

            boolean spine = random.nextBoolean();
            List<List<Float>> all = build(trail, sprites, spine, settings);
            if (all.isEmpty()) {
                continue;
            }
            // A view with some of the trail right on its edge.
            List<Float> edge = all.get(random.nextInt(all.size()));
            double half = Math.toRadians(3.0 + random.nextInt(75));
            double yaw = Math.atan2(edge.get(0), edge.get(2));
            double pitch = Math.asin(Math.min(1.0, edge.get(1) / 512.0));
            if (random.nextBoolean()) {
                yaw += random.nextBoolean() ? half : -half;
            } else {
                pitch += random.nextBoolean() ? half : -half;
            }
            settings.viewX = Math.sin(yaw) * Math.cos(pitch);
            settings.viewY = Math.sin(pitch);
            settings.viewZ = Math.cos(yaw) * Math.cos(pitch);
            settings.viewCos = Math.cos(half);
            Map<List<Float>, Integer> kept = new HashMap<>();
            for (List<Float> quad : build(trail, sprites, spine, settings)) {
                kept.merge(quad, 1, Integer::sum);
                seen++;
            }
            full += all.size();
            for (List<Float> quad : all) {
                Integer left = kept.get(quad);
                if (left != null && left > 0) {
                    kept.put(quad, left - 1);
                    continue;
                }
                double[] middle = new double[3];
                for (int v = 0; v < 4; v++) {
                    double[] corner = {quad.get(v * 3), quad.get(v * 3 + 1), quad.get(v * 3 + 2)};
                    for (int i = 0; i < 3; i++) {
                        middle[i] += corner[i] / 4.0;
                    }
                    // The edge of a sprite is all but transparent, so its corners may be cut.
                    assertTrue(sprites || cosine(corner, settings) < settings.viewCos + 1.0e-6,
                            "a quad in view is missing, round " + round);
                }
                assertTrue(cosine(middle, settings) < settings.viewCos + 1.0e-6,
                        "a quad in view is missing, round " + round);
            }
            for (int extra : kept.values()) {
                assertTrue(extra == 0, "a quad appeared that the whole sky does not have, round " + round);
            }
        }
        assertTrue(seen > 500, "nothing was in view, so nothing was tested: " + seen);
        assertTrue(seen < full * 0.9, "hardly anything was left out: " + seen + " of " + full);
    }

    private static double cosine(double[] p, TrailSettings settings) {
        return (p[0] * settings.viewX + p[1] * settings.viewY + p[2] * settings.viewZ)
                / Math.sqrt(p[0] * p[0] + p[1] * p[1] + p[2] * p[2]);
    }

    /** Every quad of the ribbon or the sprites, as its positions, texture coordinates and colours. */
    private static List<List<Float>> build(Trail trail, boolean sprites, boolean spine, TrailSettings settings) {
        MeshBuffer mesh = new MeshBuffer();
        TrailMeshBuilder ribbon = new TrailMeshBuilder();
        ribbon.spine = spine;
        SkyProjection projection = new SkyProjection(512.0);
        if (sprites) {
            new TrailPuffBuilder().build(trail, 100, 64, -50, 0.3, 0.8, 0.5, 1.0, 1.0, 1.0, 1.0,
                    projection, settings, mesh);
        } else {
            ribbon.build(trail, 100, 64, -50, 0.3, 0.8, 0.5, 1.0, projection, settings, mesh);
        }
        List<List<Float>> quads = new ArrayList<>();
        for (int q = 0; q < mesh.quadCount(); q++) {
            Float[] quad = new Float[36];
            for (int i = 0; i < 12; i++) {
                quad[i] = mesh.positions()[q * 12 + i];
            }
            for (int i = 0; i < 8; i++) {
                quad[12 + i] = mesh.uvs()[q * 8 + i];
            }
            for (int i = 0; i < 16; i++) {
                quad[20 + i] = mesh.colours()[q * 16 + i];
            }
            quads.add(Arrays.asList(quad));
        }
        return quads;
    }
}
