package dev.overflight.core.traffic;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AirspaceConsistencyTest {
    private final AircraftType type = AircraftCatalog.defaults().types().get(0);

    private Flight flight(long id) {
        return ManualTraffic.overhead(id, type, 0, 0, 1000, 100, 0, 0, 10, 0, 10, Flight.Condition.NORMAL);
    }

    @Test
    void listCannotPruneAStillVisibleTrail() {
        ManualTraffic traffic = new ManualTraffic();
        traffic.add(flight(1));
        assertEquals(0, traffic.airborne(11).size());
        assertEquals(1, traffic.collect(11, 60).size());
    }

    @Test
    void replayKeepsTheNewestServerAircraftRegardlessOfLocalTraffic() {
        AirspaceLog log = new AirspaceLog();
        ManualTraffic liveServer = new ManualTraffic();
        ManualTraffic lateServer = new ManualTraffic();
        ManualTraffic local = new ManualTraffic();
        for (int i = 0; i < ManualTraffic.MAX_FLIGHTS; i++) {
            local.add(flight(10000 + i));
        }
        for (int i = 0; i < ManualTraffic.MAX_FLIGHTS + 24; i++) {
            log.record(new AirspaceLog.Request(type.id, 0, 0, 300, 0, 0, 1, "", i));
            liveServer.add(flight(i));
        }
        for (AirspaceLog.Request request : log.active(600)) {
            lateServer.add(flight(request.issuedTick));
        }
        List<Long> ids = new ArrayList<>();
        for (Flight item : liveServer.visible(11, 60)) ids.add(item.id);
        List<Long> replayed = new ArrayList<>();
        for (Flight item : lateServer.visible(11, 60)) replayed.add(item.id);
        assertEquals(ids, replayed);
        assertEquals(ManualTraffic.MAX_FLIGHTS, local.size());
    }
}
