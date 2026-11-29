package dev.overflight.core.traffic;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.List;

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
