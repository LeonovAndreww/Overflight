package dev.overflight.core.trail;

import dev.overflight.core.traffic.Flight;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Every trail in the sky at one moment, kept for a few frames.
 *
 * What is drawn changes with every turn of the camera, but the trails do not:
 * in a tenth of a second the wind carries one about a metre, from ten
 * kilometres away a small part of a pixel. Only the end behind the aircraft
 * goes at flying speed, so that end alone is moved on between samples.
 */
public final class SkySample {
    /** Longest a sample stands, in seconds, on the shared clock and on the wall. */
    static final double STANDS_S = 0.1;
    /** An observer further than this from where it was taken has been teleported. */
    private static final double STANDS_WITHIN_M = 100.0;

    private final TrailSampler sampler = new TrailSampler();
    private final SkyCover cover = new SkyCover();
    private final List<Trail> trails = new ArrayList<Trail>();
    private List<Flight> flights = Collections.emptyList();
    private int visible;
    private boolean taken;
    private double takenS;
    private long takenNanos;
    private double x;
    private double z;
    /** The moment the ends behind the aircraft are at. */
    private double endsS;

    /**
     * Brings the last sample up to a moment, if it still stands for it.
     *
     * @param nanos {@link System#nanoTime}: a world whose clock has stopped can
     *              still be changed
     * @return false when a new one has to be taken
     */
    public boolean advance(double timeS, double x, double z, long nanos) {
        if (!taken || !(timeS >= takenS && timeS - takenS < STANDS_S)
                || nanos - takenNanos >= STANDS_S * 1.0e9
                || !(Math.abs(x - this.x) < STANDS_WITHIN_M && Math.abs(z - this.z) < STANDS_WITHIN_M)) {
            return false;
        }
        for (int i = 0; i < trails.size(); i++) {
            Trail trail = trails.get(i);
            if (trail.growing) {
                grow(trail, timeS - endsS);
            }
        }
        endsS = timeS;
        return true;
    }

    /** The newest piece is always the same age, so it only goes where the aircraft does. */
    private static void grow(Trail trail, double seconds) {
        Flight flight = trail.flight;
        TrailPoint end = trail.points.get(0);
        double emitTime = Math.min(end.emitTime + seconds, flight.startTimeS + flight.durationS);
        end.x += flight.xAt(emitTime) - flight.xAt(end.emitTime);
        end.z += flight.zAt(emitTime) - flight.zAt(end.emitTime);
        end.emitTime = emitTime;
    }

    /**
     * Samples the trail of every flight.
     *
     * @param coverM2 the most sky they may cover between them; see {@link SkyCover}
     */
    public void take(List<Flight> flights, double timeS, double x, double z, long nanos,
                     TrailSampler.Conditions air, TrailSettings settings, double coverM2) {
        this.flights = flights;
        trails.clear();
        visible = 0;
        for (int i = 0; i < flights.size(); i++) {
            Trail trail = sampler.sample(flights.get(i), timeS, air, settings);
            if (!trail.isEmpty()) {
                visible++;
            }
            trails.add(trail);
        }
        // Across all of them, before any is drawn.
        cover.limit(trails, coverM2);
        taken = true;
        takenS = timeS;
        endsS = timeS;
        takenNanos = nanos;
        this.x = x;
        this.z = z;
    }

    /** Makes the next {@link #advance} fail: the world or the settings have changed. */
    public void forget() {
        taken = false;
    }

    public List<Flight> flights() {
        return flights;
    }

    /** One for each flight, in the same order. */
    public List<Trail> trails() {
        return trails;
    }

    /** How many of the flights have a trail. */
    public int trailCount() {
        return visible;
    }
}
