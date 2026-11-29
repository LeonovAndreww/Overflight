package dev.overflight.core.traffic;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The server's memory of operator requests, replayed to players who join later. */
class AirspaceLogTest {

    private static AirspaceLog.Request at(long tick) {
        return new AirspaceLog.Request("airliner_widebody", 0.0, 0.0, 350, 90.0, 0, 1, "line", tick);
    }

    @Test
    @DisplayName("a request is replayed while its trails can hang, then forgotten")
    void expiresAfterLandingAndGrace() {
        AirspaceLog log = new AirspaceLog();
        log.record(at(1000L));
        long lifeTicks = (long) ((FlightRequests.DURATION_S - FlightRequests.PREROLL_S
                + AirspaceLog.TRAIL_GRACE_S) * 20.0);
        assertEquals(1, log.active(1000L + lifeTicks).size());
        assertTrue(log.active(1000L + lifeTicks + 1).isEmpty());
        assertEquals(0, log.size(), "forgotten, not just hidden");
    }

    @Test
    @DisplayName("the oldest request goes first when the log is full")
    void capped() {
        AirspaceLog log = new AirspaceLog();
        for (int i = 0; i < AirspaceLog.MAX_REQUESTS + 5; i++) {
            log.record(at(i));
        }
        List<AirspaceLog.Request> active = log.active(0L);
        assertEquals(AirspaceLog.MAX_REQUESTS, active.size());
        assertEquals(5L, active.get(0).issuedTick);
    }

    @Test
    @DisplayName("clear forgets everything; the returned list is a copy")
    void clearAndCopy() {
        AirspaceLog log = new AirspaceLog();
        log.record(at(1L));
        log.record(null);
        List<AirspaceLog.Request> active = log.active(1L);
        active.clear();
        assertEquals(1, log.size());
        log.clear();
        assertTrue(log.active(1L).isEmpty());
    }

    @Test
    @DisplayName("a replayed request builds the same flights as the live one")
    void replayMatchesLive() {
        AircraftType type = AircraftCatalog.defaults().byId("airliner_widebody");
        AirspaceLog.Request r = at(72000L);
        double timeS = r.issuedTick / 20.0;
        List<Flight> live = FlightRequests.build(type, r.overX, r.overZ, r.flightLevel, r.headingDeg,
                Flight.Condition.NORMAL, r.count, r.formation, timeS, 7L);
        List<Flight> replay = FlightRequests.build(type, r.overX, r.overZ, r.flightLevel, r.headingDeg,
                Flight.Condition.NORMAL, r.count, r.formation, timeS, 7L);
        assertEquals(live.get(0).startTimeS, replay.get(0).startTimeS, 0.0);
        assertEquals(live.get(0).xAt(timeS + 600.0), replay.get(0).xAt(timeS + 600.0), 0.0);
    }
}
