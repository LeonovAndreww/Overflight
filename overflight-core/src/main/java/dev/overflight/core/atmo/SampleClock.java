package dev.overflight.core.atmo;

/** Periodic simulation tick sampling without sentinel arithmetic or overflow. */
public final class SampleClock {
    private boolean sampled;
    private long last;

    public boolean sample(long now, long interval) {
        if (interval <= 0) {
            throw new IllegalArgumentException("sampling interval must be positive");
        }
        if (sampled && now >= last
                && (last > Long.MAX_VALUE - interval || now < last + interval)) {
            return false;
        }
        sampled = true;
        last = now;
        return true;
    }

    public void reset() {
        sampled = false;
    }
}
