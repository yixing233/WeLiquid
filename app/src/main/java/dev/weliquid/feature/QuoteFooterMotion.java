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
    private int appliedTop, offset;
    private float progress;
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
        // WeChat writes translationY during computeScroll, even after pre-draw.
        // Keep the correction in layout coordinates and rebase after each layout.
        int top = footer.getTop();
        int nativeTop = top == appliedTop ? top - offset : top;
        int delta = row == null ? 0 : row.getHeight() - initialHeight;
        int shift = Math.max(Math.min(delta, 0), Math.min(Math.max(delta, 0), initialTop - nativeTop));
        offset = Math.round(shift * (1f - progress));
        appliedTop = nativeTop + offset;
        if (appliedTop != top) footer.offsetTopAndBottom(appliedTop - top);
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
        if (offset != 0 && footer.getParent() == parent && footer.getTop() == appliedTop) {
            footer.offsetTopAndBottom(-offset);
        }
        footer.setAlpha(originalAlpha);
        footer.invalidate();
    }
}
