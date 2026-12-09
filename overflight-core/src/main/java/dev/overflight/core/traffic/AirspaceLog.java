package dev.overflight.core.traffic;

import java.util.ArrayList;
import java.util.List;

/**
 * What an operator has put in the sky, kept on the server so a player who joins
 * later sees the same aircraft as everyone already there.
 *
 * Only requests are kept, never flights: each carries the game tick it was
 * issued at, and a client replaying it builds exactly the flights the others
 * built at the time. A request is forgotten once its aircraft have landed and
 * their trails have had {@link #TRAIL_GRACE_S} to fade, or when the sky is
 * cleared.
 *
 * Thread-safe; a server thread records while the network thread may replay.
 */
public final class AirspaceLog {
    /** One valid request produces at least one aircraft. Retain enough
     * requests to reconstruct the last client-capacity aircraft even when
     * every request was for a single aircraft. */
    public static final int MAX_REQUESTS = ManualTraffic.MAX_FLIGHTS;
    /** How long after landing a request is still replayed, for the trails left behind. */
    public static final double TRAIL_GRACE_S = 6.0 * 3600.0;

    private static final double TICKS_PER_SECOND = 20.0;

    /** One operator request, as it travels to clients. */
    public static final class Request {
        public final String typeId;
        public final double overX;
        public final double overZ;
        public final int flightLevel;
        public final double headingDeg;
        public final int condition;
        public final int count;
        public final String formation;
        /** Game tick on the server when the operator asked. */
        public final long issuedTick;

        public Request(String typeId, double overX, double overZ, int flightLevel,
                       double headingDeg, int condition, int count, String formation,
                       long issuedTick) {
            this.typeId = typeId;
            this.overX = overX;
            this.overZ = overZ;
            this.flightLevel = flightLevel;
            this.headingDeg = headingDeg;
            this.condition = condition;
            this.count = count;
            this.formation = formation;
            this.issuedTick = issuedTick;
        }

        /** Last tick at which anything this request built can still be in the sky. */
        long forgottenAfterTick() {
            double lifeS = FlightRequests.DURATION_S - FlightRequests.PREROLL_S + TRAIL_GRACE_S;
            return issuedTick + (long) (lifeS * TICKS_PER_SECOND);
        }
    }

    private final List<Request> requests = new ArrayList<Request>();

    public synchronized void record(Request request) {
        if (request == null) {
            return;
        }
        requests.add(request);
        while (requests.size() > MAX_REQUESTS) {
            requests.remove(0); // oldest first, as on the client
        }
    }

    /**
     * Requests still worth replaying at the given game tick (the monotonic
     * game time, not the day time /time set moves), oldest first. Forgets the
     * rest.
     */
    public synchronized List<Request> active(long nowTick) {
        for (int i = requests.size() - 1; i >= 0; i--) {
            if (nowTick > requests.get(i).forgottenAfterTick()) {
                requests.remove(i);
            }
        }
        return new ArrayList<Request>(requests);
    }

    public synchronized int size() {
        return requests.size();
    }

    public synchronized void clear() {
        requests.clear();
    }
}
