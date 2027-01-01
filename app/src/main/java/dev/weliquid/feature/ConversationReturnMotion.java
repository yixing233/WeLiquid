package dev.weliquid.feature;

import android.app.Activity;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.animation.Animation;
import android.widget.ListView;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.WeakHashMap;

import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedBridge;

/** Keep just the conversation identity while a chat is open. The row may be recycled. */
final class ConversationReturnMotion {
    private static final int CHAT_PANE = 0x7f090f65;
    private static final String SWIPE_LAYOUT = "com.tencent.mm.ui.widget.SwipeBackLayout";
    private static boolean enabled;
    private static int sideDp, gapDp, radiusDp;
    private static final WeakHashMap<View, ConversationReturnMotion> origins = new WeakHashMap<>();
    private final WeakReference<ListView> list;
    private final String identity;
    private WeakReference<View> page = new WeakReference<>(null);
    private WeakReference<ConversationOpenMotion.Transition> drag = new WeakReference<>(null);
    private int side, gap;
    private float radius;

    private ConversationReturnMotion(ListView list, String identity) {
        this.list = new WeakReference<>(list);
        this.identity = identity;
    }

    static ConversationReturnMotion origin(View row) {
        String identity = ConversationListBridge.rowIdentity(row);
        return row.getParent() instanceof ListView list && identity != null && !identity.isEmpty()
                ? new ConversationReturnMotion(list, identity) : null;
    }

    void bind(View target, int side, int gap, float radius) {
        page = new WeakReference<>(target);
        this.side = side;
        this.gap = gap;
        this.radius = radius;
        origins.put(target.getRootView(), this);
    }

    static void configure(boolean animate, int inset, int spacing, int corner) {
        enabled = animate;
        sideDp = inset;
        gapDp = spacing;
        radiusDp = corner;
        if (enabled) return;
        for (ConversationReturnMotion origin : origins.values()) origin.stopDrag();
        origins.clear();
        NotificationReturnMotion.cancel();
        ConversationOpenMotion.cancelPending();
    }

    static boolean enabled() { return enabled; }

    static void init(ClassLoader loader) {
        NotificationReturnMotion.init(loader);
        try {
            Class<?> launcher = Class.forName("com.tencent.mm.ui.LauncherUI", false, loader);
            XposedBridge.hookAllMethods(launcher, "startChatting", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    if (!enabled || param.args.length == 0 || !(param.args[0] instanceof String name)) return;
                    View window = root(param.thisObject);
                    if (window == null) return;
                    ConversationReturnMotion old = origins.get(window);
                    if (old != null) {
                        old.stopDrag();
                        if (name.equals(old.identity)) return;
                    }
                    // Restore can start the fragment without a row click or an enter animation.
                    origins.put(window, new ConversationReturnMotion(ConversationListBridge.currentList(), name));
                }
            });
            XposedBridge.hookAllMethods(launcher, "closeChatting", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    if (!enabled || param.args.length != 1 || !Boolean.TRUE.equals(param.args[0])) return;
                    if (interrupt(param.thisObject, (Method) param.method)) {
                        param.setObjectExtra("reverseEntry", Boolean.TRUE);
                        param.setResult(null);
                    } else {
                        // getCurrentFragmet() stops returning the chat once closeChatting runs.
                        resolve(root(param.thisObject), null, param.thisObject);
                    }
                }

                @Override protected void afterHookedMethod(MethodHookParam param) {
                    if (!enabled || param.hasThrowable() || param.getObjectExtra("reverseEntry") != null) return;
                    View window = root(param.thisObject);
                    ConversationReturnMotion origin = origins.get(window);
                    if (origin == null) return;
                    origin.stopDrag();
                    if (param.args.length == 1 && Boolean.TRUE.equals(param.args[0])) origin.close();
                    View page = origin.page.get();
                    if (page == null || !page.isShown() || (page.getParent() instanceof View pane
                            && pane.getAnimation() != null)) origins.remove(window);
                }
            });
            XposedBridge.hookAllMethods(launcher, "onSwipe", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    if (!enabled || param.hasThrowable()) return;
                    ConversationReturnMotion origin = resolve(root(param.thisObject), null, param.thisObject);
                    if (origin != null) origin.swipe();
                }
            });
            hookBack(launcher);
            hookDragPosition(loader, launcher);
        } catch (ReflectiveOperationException | RuntimeException ignored) { }
    }

    // WeChat 8.0.76 calls this after offsetting the child, for both touch and settling.
    // The LauncherUI swipe listener can be absent after stop/resume. Keep onSwipe as
    // the primary path and only start here if it missed the first moving frame.
    private static void hookDragPosition(ClassLoader loader, Class<?> launcher) throws ReflectiveOperationException {
        Method moved = Class.forName("pj5.c", false, loader).getDeclaredMethod("k", View.class,
                int.class, int.class, int.class, int.class);
        XposedBridge.hookMethod(moved, new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                if (!enabled || param.hasThrowable() || !(param.args[0] instanceof View child)
                        || !(child.getParent() instanceof View target)
                        || !target.getClass().getName().equals(SWIPE_LAYOUT)) return;
                if (!(target.getParent() instanceof View pane) || pane.getId() != CHAT_PANE) {
                    NotificationReturnMotion.swipe(child, target);
                    return;
                }
                if (!child.getClass().getName().endsWith(".FrostedContentView")) return;
                View window = pane.getRootView();
                ConversationReturnMotion origin = origins.get(window);
                if (origin != null && origin.page.get() == target) {
                    ConversationOpenMotion.Transition motion = origin.drag.get();
                    if (motion != null && motion.followSwipe()) return;
                }
                if (child.getLeft() <= 0 || !pane.isShown()) return;
                Context owner = launcherContext(window, launcher);
                if (owner == null) owner = launcherContext(target, launcher);
                if (owner == null || root(owner) != window) return;
                origin = resolve(window, target, owner);
                if (origin != null) origin.swipe();
            }
        });
    }

    private static Context launcherContext(View view, Class<?> launcher) {
        Context context = view.getContext();
        while (!launcher.isInstance(context) && context instanceof ContextWrapper wrapper
                && wrapper.getBaseContext() != context) context = wrapper.getBaseContext();
        return launcher.isInstance(context) ? context : null;
    }

    private static ConversationReturnMotion resolve(View window, View target, Object owner) {
        if (window == null) return null;
        ConversationReturnMotion origin = origins.get(window);
        View cached = origin == null ? null : origin.page.get();
        if (cached != null && (target == null || cached == target) && cached.getRootView() == window
                && cached.getParent() instanceof View pane && pane.isShown() && cached.isShown()) return origin;
        if (target == null) {
            View pane = window.findViewById(CHAT_PANE);
            if (!(pane instanceof ViewGroup group) || !pane.isShown()) return null;
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                if (child.isShown() && SWIPE_LAYOUT.equals(child.getClass().getName())) {
                    target = child;
                    break;
                }
            }
        }
        if (target == null || !target.isShown()) return null;
        if (origin == null) {
            String identity = null;
            try {
                Object fragment = owner.getClass().getMethod("getCurrentFragmet").invoke(owner);
                if (fragment != null && fragment.getClass().getMethod("getArguments").invoke(fragment)
                        instanceof Bundle args) identity = args.getString("Chat_User");
            } catch (ReflectiveOperationException | RuntimeException ignored) { }
            origin = new ConversationReturnMotion(ConversationListBridge.currentList(), identity);
        }
        origin.stopDrag();
        float density = target.getResources().getDisplayMetrics().density;
        origin.bind(target, Math.round(sideDp * density), Math.round(gapDp * density), radiusDp * density);
        return origin;
    }

    private static void hookBack(Class<?> launcher) throws ReflectiveOperationException {
        Method close = launcher.getDeclaredMethod("closeChatting", boolean.class);
        close.setAccessible(true);
        // LauncherUI normally consumes Back while its enter animation holds the gesture lock.
        XposedBridge.hookAllMethods(launcher, "dispatchKeyEvent", new XC_MethodHook() {
            private final WeakHashMap<Object, Long> consumed = new WeakHashMap<>();

            @Override protected void beforeHookedMethod(MethodHookParam param) {
                if (param.args.length != 1 || !(param.args[0] instanceof KeyEvent key)
                        || key.getKeyCode() != KeyEvent.KEYCODE_BACK) return;
                Object owner = param.thisObject;
                if (key.getAction() == KeyEvent.ACTION_DOWN && key.getRepeatCount() == 0) {
                    consumed.remove(owner);
                    if (interrupt(owner, close)) consumed.put(owner, key.getDownTime());
                }
                Long down = consumed.get(owner);
                if (down != null && down == key.getDownTime()) {
                    // Do not let the matching key-up dispatch a second Back on the home list.
                    if (key.getAction() == KeyEvent.ACTION_UP) consumed.remove(owner);
                    param.setResult(true);
                }
            }
        });
        XposedBridge.hookAllMethods(launcher, "onBackPressed", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                if (interrupt(param.thisObject, close)) param.setResult(null);
            }
        });
        // During entry WeChat disables SwipeBackLayout's normal recognizer. Catch an
        // intentional edge swipe on this fragment while the card is still expanding.
        Class<?> swipe = Class.forName(SWIPE_LAYOUT, false, launcher.getClassLoader());
        XposedBridge.hookAllMethods(swipe, "dispatchTouchEvent", new XC_MethodHook() {
            private long downTime = -1;
            private float startX, startY;

            @Override protected void beforeHookedMethod(MethodHookParam param) {
                if (!(param.thisObject instanceof View view) || !(param.args[0] instanceof MotionEvent event)
                        || !(view.getAnimation() instanceof ConversationOpenMotion.Transition)) return;
                int action = event.getActionMasked();
                float density = view.getResources().getDisplayMetrics().density;
                if (action == MotionEvent.ACTION_DOWN) {
                    startX = event.getRawX();
                    startY = event.getRawY();
                    downTime = startX <= 32f * density ? event.getDownTime() : -1;
                    return;
                }
                if (event.getDownTime() != downTime) return;
                if (action != MotionEvent.ACTION_MOVE || event.getPointerCount() != 1) {
                    downTime = -1;
                    return;
                }
                float dx = event.getRawX() - startX, dy = Math.abs(event.getRawY() - startY);
                if (Math.max(Math.abs(dx), dy) < 14f * density) return;
                downTime = -1;
                if (dx < 1.5f * dy || dx <= 0f) return;
                Context context = launcherContext(view, launcher);
                if (context == null || !interrupt(context, close)) return;
                // Cancel the original touch target, so releasing cannot activate a chat item.
                MotionEvent cancel = MotionEvent.obtain(event);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                param.args[0] = cancel;
                param.setObjectExtra("cancelTouch", cancel);
            }

            @Override protected void afterHookedMethod(MethodHookParam param) {
                if (param.getObjectExtra("cancelTouch") instanceof MotionEvent cancel) cancel.recycle();
            }
        });
    }

    private static boolean interrupt(Object owner, Method close) {
        View window = root(owner);
        if (window == null || !window.hasWindowFocus()) return false;
        ConversationReturnMotion origin = origins.get(window);
        View target = origin == null ? null : origin.page.get();
        Animation animation = target == null ? null : target.getAnimation();
        Runnable finish = () -> {
            // Before bind(), the placeholder from startChatting will be replaced by the tapped row.
            if (root(owner) != window || (animation instanceof ConversationOpenMotion.Transition
                    && origins.get(window) != origin)) return;
            try {
                // We already drew the reverse. Keep the normal close lifecycle without a second slide.
                close.invoke(owner, false);
            } catch (ReflectiveOperationException | RuntimeException ignored) { }
        };
        if (animation instanceof ConversationOpenMotion.Transition entry) return entry.reverse(finish);
        return ConversationOpenMotion.interruptPending(window, finish);
    }

    private static View root(Object owner) {
        return owner instanceof Activity a && a.getWindow() != null ? a.getWindow().peekDecorView() : null;
    }

    private void close() {
        View target = page.get();
        if (target == null || !(target.getParent() instanceof View pane)) return;
        Animation slide = pane.getAnimation();
        if (slide == null || slide.computeDurationHint() <= 0) return;
        // Wait for the list's first layout after returning. A new message can move the row.
        ViewTreeObserver tree = pane.getViewTreeObserver();
        tree.addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                if (tree.isAlive()) tree.removeOnPreDrawListener(this);
                if (pane.getAnimation() == slide && slide.getStartTime() == Animation.START_ON_FIRST_FRAME
                        && target.getParent() == pane) begin(target, pane, slide);
                return true;
            }
        });
    }

    private void swipe() {
        ConversationOpenMotion.Transition active = drag.get();
        if (active != null && active.followSwipe()) return;
        View target = page.get();
        if (!(target instanceof ViewGroup group) || !(target.getParent() instanceof View pane)
                || animating(pane) || animating(target)) return;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getLeft() <= 0 || !child.getClass().getName().endsWith(".FrostedContentView")) continue;
            ConversationOpenMotion.Transition motion = begin(child, pane, null);
            if (motion != null) {
                drag = new WeakReference<>(motion);
                motion.followSwipe();
            }
            return;
        }
    }

    private static boolean animating(View view) {
        Animation animation = view.getAnimation();
        return animation != null && !animation.hasEnded();
    }

    private void stopDrag() {
        ConversationOpenMotion.Transition motion = drag.get();
        if (motion != null) motion.restore();
        drag.clear();
    }

    private ConversationOpenMotion.Transition begin(View content, View pane, Animation slide) {
        return begin(content, pane, slide, pane.getRootView());
    }

    // A notification owns a separate window. Only use the list belonging to its destination.
    static ConversationReturnMotion notification(View pane, String identity) {
        ConversationReturnMotion origin = new ConversationReturnMotion(ConversationListBridge.currentList(), identity);
        float density = pane.getResources().getDisplayMetrics().density;
        origin.side = Math.round(sideDp * density);
        origin.gap = Math.round(gapDp * density);
        origin.radius = radiusDp * density;
        return origin;
    }

    ConversationOpenMotion.Transition begin(View content, View pane, Animation slide, View home) {
        if (!pane.isShown() || !ValueAnimator.areAnimatorsEnabled() || animating(content)
                || content.getWidth() != pane.getWidth() || content.getHeight() <= 0
                || pane.getWidth() <= 0 || pane.getHeight() <= 0) return null;
        Destination end = destination(pane, home);
        return ConversationOpenMotion.collapse(content, pane, slide, end.bounds, radius, end.row, side, gap);
    }

    record Destination(Rect bounds, View row, float radius, int side, int gap) { }

    Destination destination(View pane, View home) {
        ListView host = list.get();
        if (host == null || !host.isAttachedToWindow() || host.getRootView() != home) {
            host = ConversationListBridge.currentList();
        }
        View row = host != null && host.isAttachedToWindow() && host.getRootView() == home
                ? ConversationListBridge.visibleRow(host, identity) : null;
        Rect bounds = rowBounds(row, pane);
        if (bounds == null) {
            // A reordered or filtered conversation may no longer have a visible destination.
            // Close in place instead of sliding sideways or zooming into an unrelated row.
            int x = pane.getWidth() / 2, y = pane.getHeight() / 2;
            bounds = new Rect(x - 1, y - 1, x + 1, y + 1);
            row = null;
        }
        return new Destination(bounds, row, radius, side, gap);
    }

    private Rect rowBounds(View row, View pane) {
        if (row == null || row.getVisibility() != View.VISIBLE || row.getHeight() <= gap * 2) return null;
        // LauncherUI temporarily translates the home page horizontally for parallax.
        // Use the row's list-local X and the actual window Y for the landing position.
        int[] xy = new int[2];
        row.getLocationInWindow(xy);
        int top = xy[1];
        pane.getLocationInWindow(xy);
        top -= xy[1];
        Rect bounds = new Rect(row.getLeft() + side, top + gap, row.getRight() - side, top + row.getHeight() - gap);
        if (!bounds.intersect(0, 0, pane.getWidth(), pane.getHeight())
                || bounds.width() < pane.getWidth() * .75f) return null;
        return bounds;
    }
}
