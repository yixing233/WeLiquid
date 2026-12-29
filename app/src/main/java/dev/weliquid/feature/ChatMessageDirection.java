package dev.weliquid.feature;

import android.view.View;
import android.view.ViewParent;

import java.util.WeakHashMap;

/** Sender direction from the chat adapter's current binding, independent of bubble geometry. */
final class ChatMessageDirection {
    private static final WeakHashMap<View, Boolean> ROWS = new WeakHashMap<>();

    private ChatMessageDirection() { }

    static void bind(View row, boolean outgoing) { ROWS.put(row, outgoing); }

    static boolean bound(View row) { return ROWS.containsKey(row); }

    static void clear(View row) { SwipeQuote.unbind(row); ROWS.remove(row); }

    static boolean isOutgoing(View bubble) {
        for (View view = bubble; view != null; ) {
            Boolean outgoing = ROWS.get(view);
            if (outgoing != null) return outgoing;
            ViewParent parent = view.getParent();
            view = parent instanceof View ? (View) parent : null;
        }
        return false;
    }
}
