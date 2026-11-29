package dev.overflight.core.traffic;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Hand-called flights: kept while airborne or trailing, forgotten after. */
class ManualTrafficTest {

    private static final AircraftType TYPE = AircraftCatalog.defaults().byId("airliner_widebody");

    private static Flight flight(long id, double start, double duration) {
        return new Flight(id, TYPE, 0.0, 0.0, 0.0, 10000.0, 230.0, start, duration, 0, 1,
                Flight.Condition.NORMAL);
    }

    @Test
    @DisplayName("a flight that has not started is kept but not reported; a landed one is forgotten")
    void collectKeepsAndForgets() {
        ManualTraffic traffic = new ManualTraffic();
        traffic.add(flight(1, 0.0, 100.0));
        traffic.add(flight(2, 500.0, 100.0));

        List<Flight> now = traffic.collect(50.0);
        assertEquals(1, now.size());
        assertEquals(1, now.get(0).id);
        assertEquals(2, traffic.size(), "future flight stays stored");

        assertTrue(traffic.collect(200.0).isEmpty());
        assertEquals(1, traffic.size(), "landed flight dropped");
    }

    @Test
    @DisplayName("the trail window keeps a landed flight until its trail could have faded")
    void trailWindow() {
        ManualTraffic traffic = new ManualTraffic();
        traffic.add(flight(1, 0.0, 100.0));
        assertEquals(1, traffic.collect(250.0, 200.0).size());
        assertTrue(traffic.collect(301.0, 200.0).isEmpty());
        assertEquals(0, traffic.size());
    }

    @Test
    @DisplayName("remove and clear report what they did")
    void removeAndClear() {
        ManualTraffic traffic = new ManualTraffic();
        traffic.add(flight(7, 0.0, 100.0));
        traffic.add(flight(8, 0.0, 100.0));
        assertTrue(traffic.remove(7));
        assertFalse(traffic.remove(7));
        assertEquals(1, traffic.clear());
        assertEquals(0, traffic.size());
    }

    @Test
    @DisplayName("overhead() puts the aircraft over the point after approachM of travel")
    void overheadPassesOverPoint() {
        double heading = Math.toRadians(90.0); // east
        double speed = 200.0;
        Flight f = ManualTraffic.overhead(3, TYPE, 100.0, 50.0, 9000.0, speed, heading,
                1000.0, 4000.0, 60.0, 3600.0, Flight.Condition.NORMAL);
        assertTrue(f.airborneAt(1000.0));
        double over = 1000.0 + 4000.0 / f.groundSpeedMs;
        assertEquals(100.0, f.xAt(over), 1.0e-3);
        assertEquals(50.0, f.zAt(over), 1.0e-3);
    }
}
