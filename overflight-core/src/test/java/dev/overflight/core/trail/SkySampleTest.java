package dev.overflight.core.trail;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.overflight.core.traffic.AircraftCatalog;
import dev.overflight.core.traffic.AircraftType;
import dev.overflight.core.traffic.Flight;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SkySampleTest {
    private static final long MS = 1000000L;
    private static final double ALL_THE_SKY = 1.0e15;
    private final TrailSettings settings = new TrailSettings();
    private final TrailSampler.Conditions damp = (flight, x, z, t, out) -> {
        out[0] = 1.0;
        out[1] = 1.0;
    };

    private static Flight flight(long id, double start, double duration) {
        AircraftType type = AircraftCatalog.defaults().byId("airliner_widebody");
        return new Flight(id, type, -20000.0, 5000.0, 1.1, 10668.0, 245.0, start, duration, 0, 1);
    }

    private SkySample taken(Flight flight, double timeS) {
        SkySample sky = new SkySample();
        sky.take(Collections.singletonList(flight), timeS, 0.0, 0.0, 0L, damp, settings, ALL_THE_SKY);
        return sky;
    }

    @Test
    @DisplayName("between samples the trail keeps up with its aircraft and looks as a new sample would")
    void keepsUpWithTheAircraft() {
        Flight flight = flight(7L, 0.0, 3600.0);
        SkySample sky = taken(flight, 1000.0);
        for (int frame = 1; frame < 10; frame++) {
            double now = 1000.0 + frame * 0.0099;
            assertTrue(sky.advance(now, 0.0, 0.0, frame * 9L * MS), "frame " + frame);
            List<TrailPoint> held = sky.trails().get(0).points;
            List<TrailPoint> fresh = new TrailSampler().sample(flight, now, damp, settings).points;
            TrailPoint end = held.get(0);
            TrailPoint exact = fresh.get(0);
            assertEquals(exact.x, end.x, 0.01);
            assertEquals(exact.y, end.y, 0.01);
            assertEquals(exact.z, end.z, 0.01);
            assertEquals(exact.emitTime, end.emitTime, 1.0e-9);
            assertEquals(exact.age, end.age, 1.0e-9);
            assertEquals(exact.halfWidth, end.halfWidth, 0.05);
            assertEquals(exact.opacity, end.opacity, 0.01);
            // The rest: the same pieces, within what the wind does in that time.
            for (TrailPoint point : held.subList(1, held.size())) {
                for (TrailPoint other : fresh) {
                    if (other.emitTime == point.emitTime) {
                        assertEquals(other.x, point.x, 1.5);
                        assertEquals(other.y, point.y, 1.5);
                        assertEquals(other.z, point.z, 1.5);
                        assertEquals(other.halfWidth, point.halfWidth, 0.5);
                        assertEquals(other.opacity, point.opacity, 0.01);
                    }
                }
            }
        }
    }

    @Test
    @DisplayName("a trail whose aircraft has gone stays where it is")
    void nothingGrowsAfterTheLeg() {
        SkySample sky = taken(flight(7L, 0.0, 600.0), 900.0);
        TrailPoint end = sky.trails().get(0).points.get(0);
        double x = end.x;
        double emitTime = end.emitTime;
        assertTrue(sky.advance(900.05, 0.0, 0.0, 50 * MS));
        assertSame(end, sky.trails().get(0).points.get(0));
        assertEquals(x, end.x);
        assertEquals(emitTime, end.emitTime);
    }

    @Test
    @DisplayName("nor does one that begins further back, in damper air than the aircraft is in now")
    void aGapBehindTheAircraftStaysOpen() {
        SkySample sky = new SkySample();
        TrailSampler.Conditions dryLately = (flight, x, z, t, out) -> {
            out[0] = t < 800.0 ? 1.0 : 0.0;
            out[1] = 1.0;
        };
        sky.take(Collections.singletonList(flight(7L, 0.0, 3600.0)), 1000.0, 0.0, 0.0, 0L,
                dryLately, settings, ALL_THE_SKY);
        TrailPoint end = sky.trails().get(0).points.get(0);
        assertTrue(end.emitTime < 900.0);
        double emitTime = end.emitTime;
        assertTrue(sky.advance(1000.05, 0.0, 0.0, 50 * MS));
        assertEquals(emitTime, end.emitTime);
    }

    @Test
    @DisplayName("a sample stands for a tenth of a second, and not for another place or world")
    void standsOnlySoLong() {
        SkySample sky = new SkySample();
        assertFalse(sky.advance(1000.0, 0.0, 0.0, 0L), "nothing taken yet");
        sky = taken(flight(7L, 0.0, 3600.0), 1000.0);
        assertTrue(sky.advance(1000.0, 0.0, 0.0, 0L));
        assertTrue(sky.advance(1000.09, 50.0, -50.0, 90 * MS));
        assertFalse(sky.advance(1000.11, 0.0, 0.0, 50 * MS), "too old");
        assertFalse(sky.advance(999.99, 0.0, 0.0, 50 * MS), "the clock went back");
        assertFalse(sky.advance(Double.NaN, 0.0, 0.0, 50 * MS));
        assertFalse(sky.advance(1000.0, 0.0, 0.0, 101 * MS), "a stopped clock");
        assertFalse(sky.advance(1000.05, 5000.0, 0.0, 50 * MS), "teleported");
        assertTrue(sky.advance(1000.05, 0.0, 0.0, 50 * MS));
        sky.forget();
        assertFalse(sky.advance(1000.05, 0.0, 0.0, 50 * MS));
    }

    @Test
    @DisplayName("flights and trails go in the same order, and only trails that are there are counted")
    void countsTrails() {
        SkySample sky = new SkySample();
        List<Flight> flights = Arrays.asList(flight(1L, 5000.0, 600.0), flight(2L, 0.0, 3600.0));
        sky.take(flights, 1000.0, 0.0, 0.0, 0L, damp, settings, ALL_THE_SKY);
        assertEquals(flights, sky.flights());
        assertEquals(2, sky.trails().size());
        assertTrue(sky.trails().get(0).isEmpty());
        assertEquals(1, sky.trailCount());
    }
}
