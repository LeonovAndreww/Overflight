package dev.overflight.core.traffic;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AircraftCatalogTest {
    @Test
    void badWeightsDropTheTypeInsteadOfPoisoningTheTotal() {
        AircraftCatalog base = AircraftCatalog.defaults();
        Map<String, Double> w = new HashMap<String, Double>();
        w.put("cargo", Double.NaN);
        w.put("bizjet", Double.POSITIVE_INFINITY);
        w.put("turboprop", -3.0);
        AircraftCatalog c = base.withWeights(w);
        assertNull(c.byId("cargo"));
        assertNull(c.byId("bizjet"));
        assertNull(c.byId("turboprop"));
        assertEquals(base.types().size() - 3, c.types().size());
        Rng rng = new Rng(7L);
        int widebody = 0;
        for (int i = 0; i < 4000; i++) {
            if (c.pick(rng).id.equals("airliner_widebody")) {
                widebody++;
            }
        }
        // 18 of ~94 -> about 19 %; the broken version always returned the last type.
        assertEquals(0.19, widebody / 4000.0, 0.04);
    }

    @Test
    void emptyCatalogIsRejectedUpFront() {
        assertThrows(IllegalArgumentException.class,
                () -> new AircraftCatalog(new java.util.ArrayList<AircraftType>()));
    }
}
