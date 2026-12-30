package dev.weliquid.feature;

import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Shared press feedback controller for all floating circular/capsule glass buttons:
 * installs {@link HeaderButtonRipple} foreground, suppresses host rectangular ripples,
 * scales both clickable target and glass backing around the pill center, and restores all
 * mutated properties losslessly on prune/dispose.
 */
final class FloatingButtonPress {
    private static final WeakHashMap<View, Binding> BOUND = new WeakHashMap<>();
    private static final WeakHashMap<View, Binding> SCALED = new WeakHashMap<>();

    private FloatingButtonPress() { }

    static float scaleOf(View view) {
        if (SCALED.isEmpty() || view == null) return 1f;
        Binding direct = BOUND.get(view);
        if (direct != null) return direct.scale;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                float childScale = scaleOfChild(group.getChildAt(i));
                if (childScale != 1f) return childScale;
            }
        }
        return 1f;
    }

    private static float scaleOfChild(View view) {
        if (view == null) return 1f;
        Binding b = BOUND.get(view);
        if (b != null) return b.scale;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                float nested = scaleOfChild(group.getChildAt(i));
                if (nested != 1f) return nested;
            }
        }
        return 1f;
    }

    /**
     * Subtracts any active press-scale offset from window coordinates read via
     * {@link View#getLocationInWindow(int[])} so geometry calculations stay drift-free mid-press.
     */
    static void unscale(View root, View view, int[] loc) {
        if (SCALED.isEmpty() || view == null || loc == null || loc.length < 2) return;
        for (View current = view; current != null && current != root;
             current = current.getParent() instanceof View ? (View) current.getParent() : null) {
            Binding b = SCALED.get(current);
            if (b != null && Math.abs(b.scale - 1f) > 0.001f) {
                loc[0] -= Math.round(b.pivotX * (1f - b.scale));
                loc[1] -= Math.round(b.pivotY * (1f - b.scale));
            }
        }
    }

    static View resolveClickable(View host, View target) {
        if (target == null) return null;
        if (target.isClickable()) return target;
        int maxW = host != null && host.getWidth() > 0 ? Math.round(host.getWidth() * 0.45f) : Integer.MAX_VALUE;
        for (ViewParent parent = target.getParent(); parent instanceof View && parent != host; parent = ((View) parent).getParent()) {
            View view = (View) parent;
            if (view.getWidth() > maxW) break;
            if (view.isClickable()) return view;
        }
        if (target instanceof ViewGroup) {
            ArrayDeque<View> queue = new ArrayDeque<>();
            queue.add(target);
            for (int visited = 0; !queue.isEmpty() && visited < 24; visited++) {
                View child = queue.removeFirst();
                if (!child.isShown()) continue;
                if (child.isClickable()) return child;
                if (child instanceof ViewGroup) {
                    ViewGroup group = (ViewGroup) child;
                    for (int i = 0; i < group.getChildCount(); i++) queue.addLast(group.getChildAt(i));
                }
            }
        }
        return target;
    }

    static final class Group {
        private final Map<View, Binding> bindings = new WeakHashMap<>();
        private final Map<View, Binding> targetToBinding = new WeakHashMap<>();
        private final Map<ViewGroup, boolean[]> clips = new WeakHashMap<>();
        private final int[] hostOrigin = new int[2], targetOrigin = new int[2];
        private final ArrayList<Binding> hostFeedback = new ArrayList<>();
        private final RectF circle = new RectF();

        View bind(View host, View target, RectF hostRect, float radius, boolean dark, Runnable onAnimate) {
            return bind(host, target, hostRect, radius, dark, onAnimate, false);
        }

        // Small native icon views can crop a larger foreground to a rectangle.
        // Keep the state and hotspot on the clickable, but paint on its glass host.
        View bindHostCircle(View host, View target, float cx, float cy, float radius,
                            boolean dark, Runnable onAnimate) {
            circle.set(cx - radius, cy - radius, cx + radius, cy + radius);
            return bind(host, target, circle, radius, dark, onAnimate, true);
        }

        private View bind(View host, View target, RectF hostRect, float radius, boolean dark,
                          Runnable onAnimate, boolean onHost) {
            if (host == null || target == null || hostRect == null || hostRect.isEmpty() || radius <= 0f) return null;
            View clickable = resolveClickable(host, target);
            if (clickable == null) return null;

            Binding binding = bindings.get(clickable);
            if (binding == null || binding.onHost != onHost) {
                if (binding != null) {
                    hostFeedback.remove(binding);
                    binding.detach();
                }
                binding = new Binding(clickable, onHost);
                bindings.put(clickable, binding);
                if (onHost) hostFeedback.add(binding);
            }
            targetToBinding.put(target, binding);
            BOUND.put(target, binding);
            BOUND.put(clickable, binding);

            unclip(host, clickable);

            host.getLocationInWindow(hostOrigin);
            unscale(host, host, hostOrigin);
            clickable.getLocationInWindow(targetOrigin);
            unscale(host, clickable, targetOrigin);

            float ownLeft = targetOrigin[0] - hostOrigin[0];
            float ownTop = targetOrigin[1] - hostOrigin[1];
            binding.hostX = ownLeft;
            binding.hostY = ownTop;
            float localLeft = hostRect.left - ownLeft;
            float localTop = hostRect.top - ownTop;
            float localRight = hostRect.right - ownLeft;
            float localBottom = hostRect.bottom - ownTop;
            float density = host.getResources().getDisplayMetrics().density;
            if (density <= 0f) density = 1f;

            binding.update(localLeft, localTop, localRight, localBottom, radius, dark, density, onAnimate);
            return clickable;
        }

        void drawHostFeedback(Canvas canvas) {
            for (int i = 0; i < hostFeedback.size(); i++) {
                Binding b = hostFeedback.get(i);
                if (b.ripple.strength() <= 0f) continue;
                int save = canvas.save();
                canvas.translate(b.hostX, b.hostY);
                canvas.scale(b.scale, b.scale, b.pivotX, b.pivotY);
                b.ripple.drawFeedback(canvas);
                canvas.restoreToCount(save);
            }
        }

        float scaleFor(View target) {
            if (target == null) return 1f;
            Binding b = targetToBinding.get(target);
            if (b != null) return b.scale;
            b = bindings.get(target);
            return b != null ? b.scale : 1f;
        }

        void prune(Set<View> liveClickables) {
            for (Iterator<Map.Entry<View, Binding>> it = bindings.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<View, Binding> entry = it.next();
                if (liveClickables == null || !liveClickables.contains(entry.getKey())) {
                    hostFeedback.remove(entry.getValue());
                    entry.getValue().detach();
                    it.remove();
                }
            }
            for (Iterator<Map.Entry<View, Binding>> it = targetToBinding.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<View, Binding> entry = it.next();
                // A toolbar has just a handful of bindings; avoid a set per frame.
                if (!bindings.containsValue(entry.getValue())) {
                    BOUND.remove(entry.getKey());
                    it.remove();
                }
            }
        }

        void clear() {
            for (Binding binding : bindings.values()) binding.detach();
            bindings.clear();
            hostFeedback.clear();
            for (View key : targetToBinding.keySet()) BOUND.remove(key);
            targetToBinding.clear();
            for (Map.Entry<ViewGroup, boolean[]> entry : clips.entrySet()) {
                ViewGroup group = entry.getKey();
                boolean[] was = entry.getValue();
                if (was[0] && !group.getClipChildren()) group.setClipChildren(true);
                if (was[1] && !group.getClipToPadding()) group.setClipToPadding(true);
            }
            clips.clear();
        }

        private static ViewParent viewParentOf(View view) { return view.getParent(); }

        private void unclip(View host, View target) {
            int depth = 0;
            for (ViewParent parent = target.getParent(); parent instanceof ViewGroup && depth++ < 8; parent = ((ViewGroup) parent).getParent()) {
                ViewGroup group = (ViewGroup) parent;
                if (!clips.containsKey(group)) {
                    clips.put(group, new boolean[]{group.getClipChildren(), group.getClipToPadding()});
                }
                if (group.getClipChildren()) group.setClipChildren(false);
                if (group.getClipToPadding()) group.setClipToPadding(false);
                if (group == host) break;
            }
        }
    }

    private static final class Binding implements HeaderButtonRipple.Listener {
        final View view;
        final HeaderButtonRipple ripple;
        final boolean onHost;
        float hostX, hostY;
        Drawable originalForeground, suppressedBackground;
        boolean foregroundOwned, backgroundSuppressed;
        float originalScaleX, originalScaleY, originalPivotX, originalPivotY;
        float pivotX, pivotY, scale = 1f;
        Runnable onAnimate;

        Binding(View view, boolean onHost) {
            this.view = view;
            this.onHost = onHost;
            ripple = new HeaderButtonRipple(HeaderButtonRipple.PRESSED_SCALE, !onHost);
            this.originalScaleX = view.getScaleX();
            this.originalScaleY = view.getScaleY();
            this.originalPivotX = view.getPivotX();
            this.originalPivotY = view.getPivotY();
            ripple.setListener(this);
        }

        void update(float left, float top, float right, float bottom, float radius,
                    boolean dark, float density, Runnable animate) {
            this.onAnimate = animate;
            if (!foregroundOwned || view.getForeground() != ripple) {
                Drawable current = view.getForeground();
                originalForeground = current instanceof HeaderButtonRipple ? null : current;
                view.setForeground(ripple);
                foregroundOwned = true;
            }
            Drawable bg = view.getBackground();
            if (bg != null && (bg instanceof RippleDrawable || bg instanceof StateListDrawable)) {
                suppressedBackground = bg;
                backgroundSuppressed = true;
                view.setBackground(null);
            }
            this.pivotX = (left + right) / 2f;
            this.pivotY = (top + bottom) / 2f;
            ripple.pill(left, top, right, bottom, radius, dark, density);
        }

        @Override public void onMotion(float nextScale, float strength) {
            this.scale = nextScale;
            if (Math.abs(nextScale - 1f) > 0.001f) {
                view.setPivotX(pivotX);
                view.setPivotY(pivotY);
                view.setScaleX(nextScale);
                view.setScaleY(nextScale);
                SCALED.put(view, this);
            } else {
                view.setScaleX(originalScaleX);
                view.setScaleY(originalScaleY);
                SCALED.remove(view);
            }
            if (onAnimate != null) onAnimate.run();
        }

        void detach() {
            ripple.setListener(null);
            ripple.stop();
            SCALED.remove(view);
            BOUND.remove(view);
            scale = 1f;
            if (foregroundOwned && view.getForeground() == ripple) {
                view.setForeground(originalForeground);
            }
            foregroundOwned = false;
            if (backgroundSuppressed && view.getBackground() == null) {
                view.setBackground(suppressedBackground);
            }
            backgroundSuppressed = false;
            suppressedBackground = null;
            view.setScaleX(originalScaleX);
            view.setScaleY(originalScaleY);
            view.setPivotX(originalPivotX);
            view.setPivotY(originalPivotY);
            onAnimate = null;
        }
    }
}
