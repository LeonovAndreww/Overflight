package dev.overflight.core.traffic;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import static org.junit.jupiter.api.Assertions.*;

class TrafficBudgetTest {
    @Test
    @Timeout(5)
    void extremeSettingsHaveABoundedCacheAndCandidateCount() {
        TrafficGenerator generator = new TrafficGenerator(AircraftCatalog.defaults());
        assertTrue(generator.collect(1, 60, 0, 0, 200000, 5000, 0, 240000).isEmpty());
        assertEquals(0, generator.cachedCellCount());
        for (int i = 0; i < 12; i++) {
            assertTrue(generator.collect(1, 60000, i * 2000000, 0, 200000,
                    5000, 64, 240000).size() <= 64);
            assertTrue(generator.cachedCellCount() <= TrafficGenerator.CACHE_LIMIT);
        }
    }

    @Test
    void zeroWeightsDoNotRestoreDefaultAircraft() {
        AircraftCatalog catalog = AircraftCatalog.defaults();
        Map<String, Double> weights = new HashMap<>();
        for (AircraftType type : catalog.types()) {
            weights.put(type.id, 0.0);
        }
        TrafficGenerator generator = new TrafficGenerator(catalog.withWeights(weights));
        assertTrue(generator.collect(1, 6000, 0, 0, 400000, 100, 50).isEmpty());
        assertEquals(0, generator.cachedCellCount());
    }
}
