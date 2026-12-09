package dev.overflight.core.atmo;

import java.lang.ref.WeakReference;

/** Tracks object identity, not seed or time, without retaining an unloaded level. */
public final class WorldScope {
    private WeakReference<Object> reference = new WeakReference<Object>(null);
    private boolean loaded;

    public boolean changed(Object current) {
        if ((current != null) == loaded && reference.get() == current) {
            return false;
        }
        reference = new WeakReference<Object>(current);
        loaded = current != null;
        return true;
    }
}
