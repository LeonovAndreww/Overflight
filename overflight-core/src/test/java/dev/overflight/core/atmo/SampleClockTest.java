package dev.overflight.core.atmo;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SampleClockTest {
    @Test
    void firstTickAndClockRewindSampleImmediately() {
        SampleClock clock = new SampleClock();
        assertTrue(clock.sample(0, 40));
        assertFalse(clock.sample(39, 40));
        assertTrue(clock.sample(40, 40));
        assertTrue(clock.sample(0, 40));
        clock.reset();
        assertTrue(clock.sample(Long.MAX_VALUE - 5, 40));
        assertFalse(clock.sample(Long.MAX_VALUE, 40));
        assertTrue(clock.sample(Long.MIN_VALUE, 40));
    }

    @Test
    void worldIdentityChangesEvenWithIdenticalBiomeAndTime() {
        WorldScope scope = new WorldScope();
        Object first = new Object(), second = new Object();
        assertFalse(scope.changed(null));
        assertTrue(scope.changed(first));
        assertFalse(scope.changed(first));
        assertTrue(scope.changed(second));
        assertTrue(scope.changed(null));
        assertFalse(scope.changed(null));
    }
}
