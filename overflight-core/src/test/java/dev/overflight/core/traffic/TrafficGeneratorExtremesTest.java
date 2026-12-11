package dev.overflight.core.traffic;

import dev.overflight.core.config.OverflightConfig;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Odd inputs (zero density, negative time, far-off coordinates) must not throw or hang. */
@Timeout(20)
class TrafficGeneratorExtremesTest {

    private static List<Flight> run(long seed, double t, double x, double z, double r,
                                    double density, int max) {
        return new TrafficGenerator(AircraftCatalog.defaults())
                .collect(seed, t, x, z, r, density, max);
    }

    @Test
    @DisplayName("zero density and zero cap give an empty list")
    void zeroes() {
        assertTrue(run(1L, 1000, 0, 0, 200000, 0, 50).isEmpty());
        assertTrue(run(1L, 1000, 0, 0, 200000, 60, 0).isEmpty());
    }

    @ParameterizedTest(name = "{0} still allows appending explicitly requested flights")
    @ValueSource(strings = {"zero cap", "abandoned", "zero weights"})
    void disabledAmbientTrafficAcceptsManualAndServerFlights(String mode) {
        double timeS = 1000.0;
        double trailWindow = 60.0;
        AircraftCatalog defaults = AircraftCatalog.defaults();
        OverflightConfig config = new OverflightConfig();
        config.traffic.preset = mode.equals("abandoned") ? "abandoned" : "busy";
        config.applyPreset();
        if (mode.equals("zero cap")) {
            config.traffic.maxAircraft = 0;
        }
        Map<String, Double> weights = new HashMap<>();
        if (mode.equals("zero weights")) {
            for (AircraftType type : defaults.types()) {
                weights.put(type.id, 0.0);
            }
        }
        TrafficGenerator generator = new TrafficGenerator(defaults.withWeights(weights));
        AircraftType type = defaults.byId("airliner_narrowbody");
        Flight local = ManualTraffic.overhead(1, type, 0, 0, 10000, 250, 0,
                timeS, 1000, 10, 200, Flight.Condition.NORMAL);
        Flight remote = ManualTraffic.overhead(2, type, 0, 0, 11000, 250, 0,
                timeS, 1000, 10, 200, Flight.Condition.NORMAL);
        ManualTraffic manual = new ManualTraffic();
        manual.add(local);
        ManualTraffic server = new ManualTraffic();
        server.add(remote);

        List<Flight> flights = generator.collect(1, timeS, 0, 0, 200000,
                config.traffic.densityPerHour, config.traffic.maxAircraft, trailWindow);
        assertTrue(flights.isEmpty());
        // The renderers build one list from independent ambient, local and server sources.
        flights.addAll(manual.collect(timeS, trailWindow));
        flights.addAll(server.visible(timeS, trailWindow));
        assertEquals(List.of(local, remote), flights);
        assertTrue(generator.collect(1, timeS, 0, 0, 200000,
                config.traffic.densityPerHour, config.traffic.maxAircraft, trailWindow).isEmpty());
    }

    @Test
    @DisplayName("negative time and far-off coordinates are fine")
    void farAndNegative() {
        assertNotNull(run(7L, -86400.0 * 400, 0, 0, 200000, 60, 50));
        assertNotNull(run(7L, 3600, 2.9e7, -2.9e7, 200000, 60, 50));
        assertNotNull(run(7L, 1e9, -1e8, 1e8, 200000, 60, 50));
    }

    @Test
    @DisplayName("a negative or tiny radius does not fail")
    void radius() {
        assertNotNull(run(7L, 3600, 0, 0, -5, 60, 50));
        assertNotNull(run(7L, 3600, 0, 0, 0, 60, 50));
    }

    @Test
    @DisplayName("NaN time or position does not hang or throw")
    void nan() {
        assertNotNull(run(7L, Double.NaN, 0, 0, 200000, 60, 50));
        assertNotNull(run(7L, 3600, Double.NaN, 0, 200000, 60, 50));
    }
}
