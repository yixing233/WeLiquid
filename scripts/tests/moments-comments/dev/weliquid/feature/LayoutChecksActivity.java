package dev.weliquid.feature;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;

/** Exercises the production gate inside an attached DecorView traversal. */
public final class LayoutChecksActivity extends Activity {
    int calls;
    boolean tested;
    View marker;
    FrameLayout host;
    final LayoutSafeUpdate update = new LayoutSafeUpdate(this::applyUpdate);
    void applyUpdate() {
        try {
            check(!host.getRootView().isInLayout(), "update must run after layout");
            check(calls++ == 0, "repeated host callbacks must coalesce");
            host.removeView(marker);
            check(marker.getParent() == null, "deferred tree edit completes");
            check(!update.defer(host), "outside-layout updates remain immediate");
            report("PASS: 5 real-window layout safety checks");
        } catch (Throwable error) { report(android.util.Log.getStackTraceString(error)); }
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        host = new FrameLayout(this) {
            @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
                super.onLayout(changed, l, t, r, b);
                if (tested) return;
                tested = true;
                try {
                    for (int i = 0; i < 20; i++)
                        check(update.defer(this) && calls == 0 && marker.getParent() == this,
                                "layout cannot edit children synchronously");
                } catch (Throwable error) { report(android.util.Log.getStackTraceString(error)); }
            }
        };
        marker = new View(this);
        host.addView(marker, new FrameLayout.LayoutParams(30, 30));
        setContentView(host);
    }
    static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
    void report(String result) {
        try (java.io.FileOutputStream out = openFileOutput("layout-result.txt", MODE_PRIVATE)) {
            out.write(result.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (java.io.IOException error) { throw new RuntimeException(error); }
    }
}
