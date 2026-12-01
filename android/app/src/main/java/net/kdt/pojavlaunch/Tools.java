package net.kdt.pojavlaunch;

import java.lang.ref.WeakReference;

public final class Tools {
    private Tools() {}

    public static <T> T getWeakReference(WeakReference<T> reference) {
        return reference == null ? null : reference.get();
    }
}
