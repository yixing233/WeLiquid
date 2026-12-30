package dev.weliquid.feature;

import android.graphics.Rect;
import android.view.View;
import android.view.ViewTreeObserver;

/** Bound the animated part of a jump by pixels, regardless of the history length. */
final class ChatBottomScroll implements ViewTreeObserver.OnPreDrawListener {
    private final View list;
    private ViewTreeObserver pending;
    private Object manager;
    private int target;

    ChatBottomScroll(View list) { this.list = list; }

    boolean start() throws ReflectiveOperationException {
        cancel();
        Object layout = ChatFooterOverlay.method(list.getClass(), "getLayoutManager").invoke(list);
        int count = count();
        if (layout == null || count <= 0) return false;
        boolean reverse = ChatFooterOverlay.field(layout.getClass(), "h").getBoolean(layout);
        target = reverse ? 0 : count - 1;
        try {
            // WeChat 8.0.76: stopScroll, then scrollToPositionWithOffset. Starting
            // another smooth scroller during a fling can carry the old velocity.
            ChatFooterOverlay.method(list.getClass(), "f1").invoke(list);
            View tail = row(layout);
            if (tail != null) {
                finish(layout, tail);
            } else {
                int space = list.getHeight() - list.getPaddingTop() - list.getPaddingBottom();
                int offset = reverse ? -travel() : Math.max(0, space - travel());
                ChatFooterOverlay.method(layout.getClass(), "P", int.class, int.class)
                        .invoke(layout, target, offset);
                manager = layout;
                pending = list.getViewTreeObserver();
                pending.addOnPreDrawListener(this);
            }
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            cancel();
            fallback(target);
        }
        return true;
    }

    private int count() throws ReflectiveOperationException {
        return (int) ChatFooterOverlay.method(list.getClass(), "getCount").invoke(list);
    }

    private View row(Object layout) throws ReflectiveOperationException {
        return (View) ChatFooterOverlay.method(layout.getClass(), "findViewByPosition", int.class)
                .invoke(layout, target);
    }

    private int travel() {
        return Math.max(1, Math.min(list.getHeight() / 4,
                Math.round(72f * list.getResources().getDisplayMetrics().density)));
    }

    private void finish(Object layout, View tail) throws ReflectiveOperationException {
        // Includes ChatTailSpacer and margins. A tall final message can still
        // extend well below the viewport after the positional jump.
        Rect bounds = new Rect();
        ChatFooterOverlay.method(layout.getClass(), "getDecoratedBoundsWithMargins", View.class, Rect.class)
                .invoke(layout, tail, bounds);
        int remaining = bounds.bottom - (list.getHeight() - list.getPaddingBottom());
        if (remaining <= 0) return;
        int animated = Math.min(remaining, travel());
        if (remaining > animated) list.scrollBy(0, remaining - animated);
        ChatFooterOverlay.method(list.getClass(), "smoothScrollBy", int.class, int.class)
                .invoke(list, 0, animated);
    }

    @Override public boolean onPreDraw() {
        Object layout = manager;
        cancel();
        if (layout == null || !list.isAttachedToWindow() || !list.isShown()) return true;
        try {
            if (layout != ChatFooterOverlay.method(list.getClass(), "getLayoutManager").invoke(list)
                    || (int) ChatFooterOverlay.method(list.getClass(), "getScrollState").invoke(list) != 0)
                return true;
            int count = count();
            if (count <= 0) return true;
            int last = ChatFooterOverlay.field(layout.getClass(), "h").getBoolean(layout) ? 0 : count - 1;
            if (last != target) {
                target = last;
                fallback(last);
            } else {
                View tail = row(layout);
                if (tail != null) finish(layout, tail);
                else fallback(last);
            }
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            try { fallback(target); } catch (ReflectiveOperationException | RuntimeException ignored) { }
        }
        return true;
    }

    private void fallback(int last) throws ReflectiveOperationException {
        try {
            ChatFooterOverlay.method(list.getClass(), "a1", int.class).invoke(list, last);
        } catch (NoSuchMethodException missing) {
            ChatFooterOverlay.method(list.getClass(), "c1", int.class).invoke(list, last);
        }
    }

    void cancel() {
        if (pending != null && pending.isAlive()) pending.removeOnPreDrawListener(this);
        pending = null;
        manager = null;
    }
}
