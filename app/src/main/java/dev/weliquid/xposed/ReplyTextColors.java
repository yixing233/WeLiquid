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
    java.util.function.Consumer<TextView> checkButton;
    boolean layoutPending = true;

    ReplyTextColors(View card, BooleanSupplier floating) {
        this.card = card;
        this.floating = floating;
        card.addOnAttachStateChangeListener(this);
        if (card.isAttachedToWindow()) onViewAttachedToWindow(card);
    }

    @Override public boolean onPreDraw() {
        boolean layout = layoutPending;
        layoutPending = false;
        if (layout && align != null) align.accept(card);
        Integer color = foreground;
        boolean pinned = floating.getAsBoolean();
        if (color == null || !pinned) {
            restore();
            if (checkButton != null && (layout || pinned)) update(card, false);
        } else {
            if (applied == null || applied.getDefaultColor() != color) applied = ColorStateList.valueOf(color);
            update(card, true);
        }
        return true;
    }

    private void update(View view, boolean tint) {
        if (view instanceof TextView text) {
            if (checkButton != null) checkButton.accept(text);
            if (tint) saved.computeIfAbsent(text, Saved::new).apply(text, applied);
        }
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) update(group.getChildAt(i), tint);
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
