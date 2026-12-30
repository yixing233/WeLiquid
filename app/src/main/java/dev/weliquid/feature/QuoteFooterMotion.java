package dev.weliquid.feature;

import android.view.View;
import android.view.ViewParent;
import android.view.ViewTreeObserver;

/** Interpolate only the layout change caused by the native quote row. */
final class QuoteFooterMotion implements ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
    private static QuoteFooterMotion current;
    private final View footer;
    private final ViewParent parent;
    private final ViewTreeObserver observer;
    private final int initialTop, initialHeight;
    private final float originalAlpha;
    private int appliedTop;
    private float progress;
    private String lastGeometry;
    private int geometrySamples;
    private final Runnable expiry = this::close;

    static QuoteFooterMotion observe(View root) {
        if (current != null) current.close();
        View footer = FloatingChatFooterFeature.visibleFooter(root);
        if (footer == null || !footer.isLaidOut()) return null;
        return current = new QuoteFooterMotion(footer);
    }

    private QuoteFooterMotion(View footer) {
        this.footer = footer;
        parent = footer.getParent();
        originalAlpha = footer.getAlpha();
        footer.setAlpha(0f);
        initialTop = footer.getTop();
        View row = ChatFooterOverlay.quote(footer);
        initialHeight = row == null ? 0 : row.getHeight();
        observer = footer.getViewTreeObserver();
        observer.addOnPreDrawListener(this);
        footer.addOnAttachStateChangeListener(this);
        footer.postDelayed(expiry, 900);
    }

    @Override public boolean onPreDraw() {
        if (parent != footer.getParent() || !footer.isShown()) {
            close();
            return true;
        }
        View row = ChatFooterOverlay.quote(footer);
        // The footer overlay already owns the native layout transition. Moving the footer a
        // second time here made its parent, wallpaper and every avatar redraw on alternating
        // frames during a left-swipe quote. Keep this listener as an alpha/visibility gate only.
        appliedTop = footer.getTop();
        if (geometrySamples < 12) {
            StringBuilder geometry = new StringBuilder();
            for (View v = footer; v != null; v = v.getParent() instanceof View ? (View) v.getParent() : null) {
                geometry.append(v.getClass().getSimpleName()).append(':').append(v.getWidth())
                        .append('x').append(v.getHeight()).append('@').append(v.getTop()).append('/').append(v.getTranslationY());
                if (v.getLayoutParams() instanceof android.view.ViewGroup.MarginLayoutParams p)
                    geometry.append('[').append(p.topMargin).append(',').append(p.bottomMargin).append(']');
                geometry.append(' ');
            }
            String sample = geometry.toString();
            if (!sample.equals(lastGeometry)) {
                lastGeometry = sample; geometrySamples++;
                android.util.Log.i("WeLiquidQuote", sample);
            }
        }
        return true;
    }

    static void position(View footer) {
        // Tail measurement runs before this listener after a native re-layout.
        // Apply the same visual top first so spacing never alternates with native top.
        if (current != null && current.footer == footer) current.onPreDraw();
    }

    void update(float progress) {
        this.progress = progress;
        if (footer.getAlpha() != originalAlpha) footer.setAlpha(originalAlpha);
    }

    static float growth(View footer) {
        return current != null && current.footer == footer && current.initialHeight == 0 ? current.progress : 1f;
    }

    @Override public void onViewAttachedToWindow(View view) {}
    @Override public void onViewDetachedFromWindow(View view) { close(); }

    void close() {
        if (current != this) return;
        current = null;
        footer.removeCallbacks(expiry);
        footer.removeOnAttachStateChangeListener(this);
        if (observer.isAlive()) observer.removeOnPreDrawListener(this);
        footer.setAlpha(originalAlpha);
        footer.invalidate();
    }
}
