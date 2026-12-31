package dev.weliquid.feature;

import android.view.View;
import java.lang.ref.WeakReference;

/** A host callback can run inside DecorView's child loop. Never edit its tree there. */
final class LayoutSafeUpdate implements Runnable {
    private final Runnable update;
    private WeakReference<View> queued;

    LayoutSafeUpdate(Runnable update) { this.update = update; }

    boolean defer(View view) {
        View root = view.getRootView();
        if (!root.isInLayout()) return false;
        if (queued == null) {
            queued = new WeakReference<>(root);
            root.post(this);
        }
        return true;
    }

    @Override public void run() {
        View root = queued == null ? null : queued.get();
        queued = null;
        if (root != null && root.isAttachedToWindow()) update.run();
    }
}
