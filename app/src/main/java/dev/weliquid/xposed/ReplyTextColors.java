package dev.weliquid.xposed;

import android.content.res.ColorStateList;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.TextView;
import java.util.IdentityHashMap;
import java.util.function.BooleanSupplier;

/** Follow the status bar while the reply is floating, restoring native shade colors. */
final class ReplyTextColors implements ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
    static volatile Integer foreground;
    private final View card;
    private final BooleanSupplier floating;
    private final IdentityHashMap<TextView, Saved> saved = new IdentityHashMap<>();
    private ViewTreeObserver observer;
    private ColorStateList applied;
    java.util.function.Consumer<View> align;
    boolean layoutPending = true;

    ReplyTextColors(View card, BooleanSupplier floating) {
        this.card = card;
        this.floating = floating;
        card.addOnAttachStateChangeListener(this);
        if (card.isAttachedToWindow()) onViewAttachedToWindow(card);
    }

    @Override public boolean onPreDraw() {
        if (layoutPending && align != null) {
            layoutPending = false;
            align.accept(card);
        }
        Integer color = foreground;
        if (color == null || !floating.getAsBoolean()) {
            restore();
            return true;
        }
        if (applied == null || applied.getDefaultColor() != color) applied = ColorStateList.valueOf(color);
        tint(card);
        return true;
    }

    private void tint(View view) {
        if (view instanceof TextView text) {
            Saved state = saved.computeIfAbsent(text, Saved::new);
            state.apply(text, applied);
        }
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) tint(group.getChildAt(i));
        }
    }

    private void restore() {
        saved.forEach((view, state) -> state.restore(view));
        saved.clear();
    }

    void stop() {
        restore();
        if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(this);
        card.removeOnAttachStateChangeListener(this);
    }

    @Override public void onViewAttachedToWindow(View view) {
        if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(this);
        observer = view.getViewTreeObserver();
        observer.addOnPreDrawListener(this);
    }
    @Override public void onViewDetachedFromWindow(View view) { stop(); }

    private static final class Saved {
        ColorStateList text, hint, link, applied;

        Saved(TextView view) {
            text = view.getTextColors();
            hint = view.getHintTextColors();
            link = view.getLinkTextColors();
        }

        void apply(TextView view, ColorStateList color) {
            if (view.getTextColors() != applied) text = view.getTextColors();
            if (view.getHintTextColors() != applied) hint = view.getHintTextColors();
            if (view.getLinkTextColors() != applied) link = view.getLinkTextColors();
            if (view.getTextColors() != color) view.setTextColor(color);
            if (view.getHintTextColors() != color) view.setHintTextColor(color);
            if (view.getLinkTextColors() != color) view.setLinkTextColor(color);
            applied = color;
        }

        void restore(TextView view) {
            if (view.getTextColors() == applied) view.setTextColor(text);
            if (view.getHintTextColors() == applied) view.setHintTextColor(hint);
            if (view.getLinkTextColors() == applied) view.setLinkTextColor(link);
        }
    }
}
