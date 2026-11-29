package dev.overflight.core.traffic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ManualTrafficCapTest {
    @Test
    void oldestFlightsAreDroppedPastTheCap() {
        ManualTraffic traffic = new ManualTraffic();
        AircraftType type = AircraftCatalog.defaults().types().get(0);
        int total = ManualTraffic.MAX_FLIGHTS + 50;
        for (int i = 0; i < total; i++) {
            traffic.add(ManualTraffic.overhead(i, type, 0, 0, 10000, 230, 0, 0, 0, 0, 1e9,
                    Flight.Condition.NORMAL));
        }
        assertEquals(ManualTraffic.MAX_FLIGHTS, traffic.size());
        assertFalse(traffic.remove(0));
        assertTrue(traffic.remove(total - 1));
    }
}
