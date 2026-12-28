package dev.overflight.core.traffic;

import java.util.ArrayList;
import java.util.List;

/**
 * What waits for an ordered aircraft to pass over the point it was aimed at.
 *
 * The mod only says when that moment comes. What it means -- a crate, a
 * wreck, a message, nothing -- is for whoever ordered the aircraft, so what is
 * kept here is whatever the caller handed over.
 *
 * Times are the monotonic game time in ticks, the clock flights are built from.
 * Kept in memory only, like {@link AirspaceLog}. Thread-safe.
 */
public final class OverheadQueue<T> {
    /** As many as there can be ordered aircraft; past that the oldest go first, as they do. */
    public static final int MAX_WAITING = ManualTraffic.MAX_FLIGHTS;

    private static final class Entry<T> {
        final long dueTick;
        final T what;

        Entry(long dueTick, T what) {
            this.dueTick = dueTick;
            this.what = what;
        }
    }

    private final List<Entry<T>> waiting = new ArrayList<Entry<T>>();

    public synchronized void add(long dueTick, T what) {
        waiting.add(new Entry<T>(dueTick, what));
        while (waiting.size() > MAX_WAITING) {
            waiting.remove(0);
        }
    }

    /**
     * Takes out everything whose moment has come, earliest first and in the
     * order added within one tick. The result is the caller's own list, so
     * acting on it may add to this queue.
     */
    public synchronized List<T> takeDue(long nowTick) {
        List<T> due = new ArrayList<T>();
        while (true) {
            int next = -1;
            for (int i = 0; i < waiting.size(); i++) {
                long tick = waiting.get(i).dueTick;
                if (tick <= nowTick && (next < 0 || tick < waiting.get(next).dueTick)) {
                    next = i;
                }
            }
            if (next < 0) {
                return due;
            }
            due.add(waiting.remove(next).what);
        }
    }

    public synchronized int size() {
        return waiting.size();
    }

    /** Forgets everything, returning how much was waiting. */
    public synchronized int clear() {
        int forgotten = waiting.size();
        waiting.clear();
        return forgotten;
    }
}
