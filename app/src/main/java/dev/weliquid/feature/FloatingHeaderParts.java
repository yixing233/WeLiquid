package dev.weliquid.feature;

import android.graphics.RectF;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.RelativeLayout;
import android.widget.TextView;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/**
 * Per-frame extras on the floating chat header's native parts (back / title / menu), for both
 * the integrated and the separated style:
 * <ul>
 *   <li>unified tactile scale + specular glass press feedback ({@link FloatingButtonPress}) on
 *       the back button and every visible menu action;</li>
 *   <li>in the integrated style, the title's {@code NoMeasuredTextView} limit is lifted to the
 *       width it really has ({@link FloatingHeaderStyle.TitleState#lift}); the separated style
 *       does this in its own title fit.</li>
 * </ul>
 * Everything is restorable: foregrounds, backgrounds, scales and title limits return on {@link #restore}.
 */
final class FloatingHeaderParts {
    private FloatingHeaderParts() { }

    static final class State {
        final View header; final RelativeLayout root; final View back, title, menu;
        FloatingHeaderStyle.TitleState titleFit;
        final FloatingButtonPress.Group press = new FloatingButtonPress.Group();
        State(View header, RelativeLayout root, View[] parts) {
            this.header = header; this.root = root; back = parts[0]; title = parts[1]; menu = parts[2];
        }
        boolean valid(View current) {
            return header == current && root.isAttachedToWindow()
                    && back.getParent() == root && title.getParent() == root && menu.getParent() == root;
        }
    }

    static State apply(View header, State state, boolean separated) {
        if (header == null) { restore(state); return null; }
        if (state == null || !state.valid(header)) {
            restore(state);
            RelativeLayout root = FloatingHeaderStyle.headerRoot(header);
            View[] parts = root == null ? null : FloatingHeaderStyle.parts(root);
            if (parts == null) return null;
            state = new State(header, root, parts);
        }
        if (separated) {
            // The separated style owns the title host width and its texts; never fight it.
            if (state.titleFit != null) { state.titleFit.restore(); state.titleFit = null; }
        } else {
            if (state.titleFit == null) state.titleFit = new FloatingHeaderStyle.TitleState(state.title);
            state.titleFit.lift(0, false);
        }
        ripples(state, separated);
        return state;
    }

    static void restore(State state) {
        if (state == null) return;
        if (state.titleFit != null) { state.titleFit.restore(); state.titleFit = null; }
        state.press.clear();
    }

    private static void ripples(State state, boolean separated) {
        RelativeLayout root = state.root;
        int height = root.getHeight();
        if (height <= 0 || !root.isShown()) return;
        float density = root.getResources().getDisplayMetrics().density;
        if (density <= 0f) density = 1f;
        // Separated: the drawn pill (diameter = header height). Integrated: an M3 icon-button state layer.
        float radius = separated ? height / 2f : Math.min(height / 2f, 20f * density);
        float centerY = height / 2f;
        boolean dark = SettingsTheme.isDark(root.getContext());
        Runnable redraw = separated ? () -> FloatingHeaderStyle.invalidateSeparated(root) : null;
        Set<View> live = new HashSet<>();
        View back = clickable(state.back);
        if (back != null) {
            RectF pill = new RectF();
            boolean capsule = separated && FloatingHeaderStyle.backPill(root, state.back, pill);
            if (capsule && !pill.isEmpty()) {
                View bound = state.press.bind(root, back, pill, pill.height() / 2f, dark, redraw);
                if (bound != null) live.add(bound);
            } else {
                RectF icon = backIcon(root, state.back);
                float centerX = icon != null ? icon.centerX() : bounds(root, back).centerX();
                pill.set(centerX - radius, centerY - radius, centerX + radius, centerY + radius);
                View bound = state.press.bind(root, back, pill, radius, dark, redraw);
                if (bound != null) live.add(bound);
            }
        }
        ViewGroup menu = menuContainer(state.menu);
        if (menu != null) {
            java.util.List<View> visibleActions = new java.util.ArrayList<>();
            java.util.List<Float> centers = new java.util.ArrayList<>();
            for (int i = 0; i < menu.getChildCount(); i++) {
                View action = menu.getChildAt(i);
                if (!visibleAction(action)) continue;
                RectF b = bounds(root, action);
                float cx = action instanceof ImageView
                        ? b.left + action.getPaddingLeft() + Math.max(0f, b.width() - action.getPaddingLeft() - action.getPaddingRight()) / 2f
                        : b.centerX();
                visibleActions.add(action);
                centers.add(cx);
            }
            float actionRadius = radius;
            if (separated && centers.size() >= 2) {
                java.util.List<Float> sorted = new java.util.ArrayList<>(centers);
                sorted.sort(Float::compare);
                float spacing = 4f * density;
                float size = height;
                for (int i = 1; i < sorted.size(); i++) {
                    size = Math.min(size, sorted.get(i) - sorted.get(i - 1) - spacing);
                }
                if (size > 0f) actionRadius = size / 2f;
            }
            for (int i = 0; i < visibleActions.size(); i++) {
                View action = visibleActions.get(i);
                View target = clickable(action);
                if (target == null) continue;
                float cx = centers.get(i);
                RectF card = new RectF(cx - actionRadius, centerY - actionRadius, cx + actionRadius, centerY + actionRadius);
                View bound = state.press.bind(root, target, card, actionRadius, dark, redraw);
                if (bound != null) live.add(bound);
            }
        }
        state.press.prune(live);
    }

    /** The view that actually receives the press: the host itself or its first clickable descendant. */
    private static View clickable(View host) {
        ArrayDeque<View> queue = new ArrayDeque<>(); queue.add(host);
        for (int count = 0; !queue.isEmpty() && count < 32; count++) {
            View view = queue.removeFirst();
            if (!view.isShown()) continue;
            if (view.isClickable()) return view;
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) queue.add(group.getChildAt(i));
            }
        }
        return null;
    }

    /** Same rule as the separated decoration: the visible back icon, not the wider host. */
    private static RectF backIcon(View root, View host) {
        ArrayDeque<View> queue = new ArrayDeque<>(); queue.add(host);
        for (int count = 0; !queue.isEmpty() && count < 64; count++) {
            View child = queue.removeFirst();
            if (!child.isShown()) continue;
            if (child instanceof ImageView) {
                RectF b = bounds(root, child);
                if (b.width() > child.getPaddingLeft() + child.getPaddingRight()) {
                    return new RectF(b.left + child.getPaddingLeft(), b.top, b.right - child.getPaddingRight(), b.bottom);
                }
            }
            if (child instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) child;
                for (int i = 0; i < group.getChildCount(); i++) queue.add(group.getChildAt(i));
            }
        }
        return null;
    }

    /** The right part wraps one menu container (WeChat's WXActionMenuView); actions live inside it. */
    private static ViewGroup menuContainer(View host) {
        if (!(host instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) host;
        for (int i = 0; i < group.getChildCount(); i++) {
            if (group.getChildAt(i) instanceof ViewGroup) return (ViewGroup) group.getChildAt(i);
        }
        return group;
    }

    /** Empty action slots the host keeps across style switches get no ripple. */
    private static boolean visibleAction(View action) {
        if (!action.isShown() || action.getWidth() <= 0 || action.getHeight() <= 0) return false;
        if (!"com.tencent.mm.ui.widget.WXActionMenuView".equals(action.getClass().getName())) return true;
        ArrayDeque<View> queue = new ArrayDeque<>(); queue.add(action);
        for (int visited = 0; !queue.isEmpty() && visited < 64; visited++) {
            View content = queue.removeFirst();
            if (!content.isShown()) continue;
            if (content instanceof ImageView && ((ImageView) content).getDrawable() != null) return true;
            if (content instanceof TextView) {
                CharSequence text = ((TextView) content).getText();
                if (text != null && text.length() > 0) return true;
            }
            if (content instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) content;
                for (int i = 0; i < group.getChildCount(); i++) queue.add(group.getChildAt(i));
            }
        }
        return false;
    }

    private static RectF bounds(View root, View view) {
        int[] r = new int[2], v = new int[2];
        root.getLocationInWindow(r); view.getLocationInWindow(v);
        FloatingButtonPress.unscale(root, view, v);
        return new RectF(v[0] - r[0], v[1] - r[1], v[0] - r[0] + view.getWidth(), v[1] - r[1] + view.getHeight());
    }
}
