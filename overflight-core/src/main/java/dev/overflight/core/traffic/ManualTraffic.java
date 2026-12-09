package dev.overflight.core.traffic;

import java.util.ArrayList;
import java.util.List;

/**
 * Flights that were asked for rather than derived.
 *
 * Ambient traffic needs no storage because it follows from a seed, but a flight
 * someone called up by hand has to be kept somewhere. This is that somewhere,
 * and it is what a debug command, an admin command and the public API all put
 * their aircraft into.
 */
public final class ManualTraffic {
    /** Upper bound on stored flights, so repeated requests cannot grow memory without limit. */
    public static final int MAX_FLIGHTS = 256;

    private final List<Flight> flights = new ArrayList<Flight>();

    /** Puts an aircraft into the sky. Returns it so a caller can report the id. */
    public synchronized Flight add(Flight flight) {
        flights.add(flight);
        while (flights.size() > MAX_FLIGHTS) {
            flights.remove(0); // oldest request goes first
        }
        return flight;
    }

    /** Read-only list/API snapshot; querying must not erase visible trails. */
    public synchronized List<Flight> airborne(double timeS) {
        return visible(timeS, 0.0);
    }

    /** View with a caller-specific trail window without changing canonical flight ownership. */
    public synchronized List<Flight> visible(double timeS, double trailWindowS) {
        List<Flight> visible = new ArrayList<Flight>();
        for (int i = flights.size() - 1; i >= 0; i--) {
            Flight flight = flights.get(i);
            if (timeS >= flight.startTimeS && timeS <= flight.startTimeS + flight.durationS + trailWindowS) {
                visible.add(flight);
            }
        }
        return visible;
    }

    /** Everything still airborne at the given moment, forgetting whatever has landed. */
    public synchronized List<Flight> collect(double timeS) {
        return collect(timeS, 0.0);
    }

    /**
     * Everything airborne, or landed recently enough that its trail could still
     * be hanging, at the given moment. Forgets the rest.
     */
    public synchronized List<Flight> collect(double timeS, double trailWindowS) {
        List<Flight> alive = new ArrayList<Flight>();
        for (int i = flights.size() - 1; i >= 0; i--) {
            Flight flight = flights.get(i);
            if (timeS > flight.startTimeS + flight.durationS + trailWindowS) {
                flights.remove(i);
            } else if (timeS >= flight.startTimeS) {
                alive.add(flight);
            }
        }
        return alive;
    }

    /** Removes one flight by id. */
    public synchronized boolean remove(long id) {
        for (int i = 0; i < flights.size(); i++) {
            if (flights.get(i).id == id) {
                flights.remove(i);
                return true;
            }
        }
        return false;
    }

    public synchronized int size() {
        return flights.size();
    }

    public synchronized int clear() {
        int removed = flights.size();
        flights.clear();
        return removed;
    }

    /**
     * Builds a flight that passes directly over a point.
     *
     * The aircraft is placed short of the observer and given a head start, so it
     * arrives already trailing instead of appearing with nothing behind it.
     *
     * @param headingRad where the aircraft is going: 0 is north, increasing clockwise
     * @param approachM  how far short of the observer it currently is
     * @param prerollS   how long it has already been flying
     */
    public static Flight overhead(long id, AircraftType type, double overX, double overZ,
                                  double altitudeM, double speedMs, double headingRad,
                                  double timeS, double approachM, double prerollS,
                                  double durationS, Flight.Condition condition) {
        double dirX = StrictMath.sin(headingRad);
        double dirZ = -StrictMath.cos(headingRad);

        // Where it should be right now, then wound back along its own track.
        double nowX = overX - dirX * approachM;
        double nowZ = overZ - dirZ * approachM;
        double startX = nowX - dirX * speedMs * prerollS;
        double startZ = nowZ - dirZ * speedMs * prerollS;

        return new Flight(id, type, startX, startZ, headingRad, altitudeM, speedMs,
                timeS - prerollS, durationS, 0, 1, condition);
    }
}
