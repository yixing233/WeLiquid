package dev.weliquid.xposed;

import android.app.KeyguardManager;
import android.app.RemoteInput;
import android.content.res.Resources;
import android.graphics.*;
import android.widget.ImageButton;
import android.service.notification.StatusBarNotification;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.EditText;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.WeakHashMap;

/** HyperOS 4. Native RemoteInput tag matching adapted from Xinhuaaa/shadereply
 * ReplyModule @270a570, GPL-3.0. No private input editor or message transport. */
final class ShadeGestures extends XC_MethodHook {
    private static final String TOKEN = "dev.weliquid.REPLY.token";
    private final Method entry, expand, isPinned, heightChanged;
    private final Field sbn, headsUp, expandedPinned;
    private final Class<?> row;
    private static int inputTag;
    private final WeakHashMap<Object, Pull> pulls = new WeakHashMap<>();
    private final WeakHashMap<View, String> opening = new WeakHashMap<>();
    private record Target(String token, int flags) {}
    private static final class Pull {
        final float x, y;
        final MotionEvent down;
        int height, limit, preview;
        boolean editing;
        final Target target;
        final View row;
        Runnable hold;
        boolean claimed, opened, cancelled;
        Pull(View row, MotionEvent e, Target target) {
            this.row = row; down = MotionEvent.obtain(e); x = e.getRawX(); y = e.getRawY(); this.target = target;
        }
        void stopHold() { if (hold != null) row.removeCallbacks(hold); }
    }

    static void install(ClassLoader loader) throws ReflectiveOperationException {
        ShadeGestures hooks = new ShadeGestures(loader);
        try { hooks.installBanner(loader); android.util.Log.i("WeLiquidShade", "banner dispatch installed"); }
        catch (ReflectiveOperationException | RuntimeException error) { XposedBridge.log(error); }
        try { hooks.installLongPress(); XposedBridge.log("ShadeGestures: row long press installed"); }
        catch (RuntimeException error) { XposedBridge.log(error); }
        try { hooks.installReplyButtons(); }
        catch (RuntimeException error) { XposedBridge.log(error); }
        try { hooks.installEditor(loader); XposedBridge.log("ShadeGestures: send button installed"); }
        catch (ReflectiveOperationException | RuntimeException error) { XposedBridge.log(error); }
    }

    private ShadeGestures(ClassLoader loader) throws ReflectiveOperationException {
        inputTag = Resources.getSystem().getIdentifier("remote_input_tag", "id", "android");
        row = loader.loadClass("com.android.systemui.statusbar.notification.row.ExpandableNotificationRow");
        entry = row.getDeclaredMethod("getEntry");
        sbn = entry.getReturnType().getDeclaredField("mSbn");
        headsUp = row.getDeclaredField("mIsHeadsUp");
        expand = row.getDeclaredMethod("setUserExpanded", boolean.class);
        isPinned = row.getDeclaredMethod("isPinned");
        expandedPinned = row.getDeclaredField("mExpandedWhenPinned");
        heightChanged = row.getDeclaredMethod("notifyHeightChanged", String.class, boolean.class);
        isPinned.setAccessible(true);
        expandedPinned.setAccessible(true);
        heightChanged.setAccessible(true);
        entry.setAccessible(true);
        sbn.setAccessible(true);
        headsUp.setAccessible(true);
        expand.setAccessible(true);
    }

    private void installLongPress() {
        for (Method method : row.getDeclaredMethods()) {
            String name = method.getName();
            if (!(name.equals("doLongClickCallback") || name.equals("doLongClickCallback$1"))) continue;
            if (method.getReturnType() == void.class || method.getReturnType() == boolean.class)
                XposedBridge.hookMethod(method, this);
        }
    }

    private boolean replaying;
    private final WeakHashMap<View, BannerReplyMotion.ButtonFrame> origins = new WeakHashMap<>();
    private final WeakHashMap<View, Boolean> pullOpen = new WeakHashMap<>();
    private Method hit, actual, resize, maxHeight;
    private Class<?> stack;
    private java.lang.ref.WeakReference<View> cachedStack = new java.lang.ref.WeakReference<>(null);

    private View findStack(View v) {
        if (stack.isInstance(v)) return v;
        if (v instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); ++i) {
            View found = findStack(g.getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }

    private View bannerAt(View window, MotionEvent e) throws ReflectiveOperationException {
        View list = cachedStack.get();
        if (list == null || list.getRootView() != window.getRootView() || !list.isShown()) {
            list = findStack(window);
            cachedStack = new java.lang.ref.WeakReference<>(list);
        }
        if (list == null || !list.isShown()) return null;
        Object item = hit.invoke(list, e.getRawX(), e.getRawY());
        if (!(item instanceof View v) || !row.isInstance(v) || !v.isShown()
                || !(headsUp.getBoolean(v) || (boolean) isPinned.invoke(v))) return null;
        Rect bounds = new Rect();
        return v.getGlobalVisibleRect(bounds) && bounds.contains((int)e.getX(), (int)e.getY()) ? v : null;
    }

    // Hold DOWN only on eligible, unlocked WeChat banners. Replay it before native
    // taps, horizontal swipes and compact swipe-up, before letting MOVE/UP through.
    private void handBack(View window, Pull pull) {
        pulls.remove(window);
        pull.stopHold();
        replaying = true;
        try { window.dispatchTouchEvent(pull.down); }
        finally { replaying = false; pull.down.recycle(); }
    }

    private void installBanner(ClassLoader loader) throws ReflectiveOperationException {
        stack = loader.loadClass("com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout");
        hit = stack.getDeclaredMethod("getChildAtRawPosition", float.class, float.class);
        actual = loader.loadClass("com.android.systemui.statusbar.notification.row.ExpandableView").getDeclaredMethod("getActualHeight");
        resize = row.getDeclaredMethod("setActualHeight", int.class, boolean.class);
        maxHeight = row.getDeclaredMethod("getMaxContentHeight");
        for (Method m : new Method[]{hit, actual, resize, maxHeight}) m.setAccessible(true);
        Class<?> shade = loader.loadClass("com.android.systemui.shade.NotificationShadeWindowView");
        Method dispatch = shade.getDeclaredMethod("dispatchTouchEvent", MotionEvent.class);
        XposedBridge.hookMethod(dispatch, new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) throws ReflectiveOperationException {
                if (replaying) return;
                View window = (View) p.thisObject;
                MotionEvent e = (MotionEvent) p.args[0];
                int action = e.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    clear(window);
                    View v = bannerAt(window, e);
                    if (v == null) return;
                    Target t = target(v);
                    if (t == null || button(v, false) == null) return;
                    boolean editing = v.findFocus() instanceof EditText;
                    if (editing && (t.flags & 1) == 0) return;
                    Pull start = new Pull(v, e, t);
                    start.editing = editing;
                    pulls.put(window, start);
                    if (!editing && (t.flags & 2) != 0) {
                        start.hold = () -> {
                            if (pulls.get(window) != start || start.claimed) return;
                            try { start.opened = open(v, t, false); }
                            catch (ReflectiveOperationException | RuntimeException error) { XposedBridge.log(error); }
                        };
                        v.postDelayed(start.hold, ViewConfiguration.getLongPressTimeout());
                    }
                    p.setResult(true);
                    return;
                }
                Pull pull = pulls.get(window);
                if (pull == null) return;
                float dy = e.getRawY() - pull.y, dx = Math.abs(e.getRawX() - pull.x);
                float d = window.getResources().getDisplayMetrics().density;
                if (!pull.claimed && !pull.opened) {
                    if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_DOWN) {
                        handBack(window, pull);
                        return;
                    }
                    int slop = ViewConfiguration.get(window.getContext()).getScaledTouchSlop();
                    if (action == MotionEvent.ACTION_MOVE && Math.max(dx, Math.abs(dy)) > slop) {
                        if ((pull.target.flags & 1) == 0 || Math.abs(dy) <= dx || (!pull.editing && dy < 0)) {
                            handBack(window, pull);
                            return;
                        }
                        pull.stopHold();
                        pull.claimed = true;
                        pull.height = (int) actual.invoke(pull.row);
                        pull.limit = (int) maxHeight.invoke(pull.row);
                        android.util.Log.i("WeLiquidShade", "banner drag claimed");
                    }
                }
                p.setResult(true);
                if (action == MotionEvent.ACTION_POINTER_DOWN) pull.cancelled = true;
                if (action == MotionEvent.ACTION_MOVE && pull.claimed && !pull.cancelled && !pull.editing
                        && pull.height > 0 && pull.limit > pull.height && pull.target.equals(target(pull.row))) {
                    int delta = Math.round(Math.max(0, Math.min(76*d, dy * .72f)));
                    pull.preview = Math.min(pull.limit, pull.height + delta);
                    resize.invoke(pull.row, pull.preview, true);
                }
                if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP) {
                    boolean commit = pull.claimed && !pull.cancelled && action == MotionEvent.ACTION_UP
                            && dy > dx && dy >= 32*d && !pull.editing && pull.target.equals(target(pull.row));
                    try {
                        if (commit && open(pull.row, pull.target, true)) pull.preview = 0;
                    } finally { clear(window); }
                    if (!pull.claimed || pull.cancelled || action != MotionEvent.ACTION_UP || Math.abs(dy) <= dx
                            || !pull.target.equals(target(pull.row))) return;
                    if (pull.editing && dy <= -32*d && pull.row.findFocus() instanceof EditText input) {
                        input.clearFocus();
                        if ((boolean)isPinned.invoke(pull.row)) {
                            expandedPinned.setBoolean(pull.row, false);
                            heightChanged.invoke(pull.row, "WeLiquid.collapse", true);
                        } else expand.invoke(pull.row, false);
                    }
                }
            }
        });
    }

    private void clear(Object helper) throws ReflectiveOperationException {
        Pull pull = pulls.remove(helper);
        if (pull == null) return;
        pull.stopHold();
        pull.down.recycle();
        if (pull.preview > 0 && pull.row.isAttachedToWindow() && (int)actual.invoke(pull.row) == pull.preview)
            resize.invoke(pull.row, pull.height, false);
    }

    private Target target(View v) throws ReflectiveOperationException {
        Object item = entry.invoke(v);
        if (item == null || !(sbn.get(item) instanceof StatusBarNotification n)
                || !"com.tencent.mm".equals(n.getPackageName())) return null;
        var extras = n.getNotification().extras;
        int flags = extras.getInt("dev.weliquid.REPLY.gestures", 0);
        if ((flags & 3) == 0) return null;
        String token = extras.getString(TOKEN);
        KeyguardManager keyguard = v.getContext().getSystemService(KeyguardManager.class);
        if (token == null || keyguard == null || keyguard.isKeyguardLocked()) return null;
        return new Target(token, flags);
    }

    @Override protected void beforeHookedMethod(MethodHookParam p) throws ReflectiveOperationException {
        if (!(p.thisObject instanceof View v) || v.findFocus() instanceof EditText) return;
        Target t = target(v);
        if (t != null && (t.flags & 2) != 0 && open(v, t, false))
            p.setResult(((Method) p.method).getReturnType() == boolean.class ? Boolean.TRUE : null);
    }

    // HyperOS has separate heads-up and expanded action views. Decorate only
    // our RemoteInput action, including the template that is currently hidden.
    private void installReplyButtons() {
        XC_MethodHook update = new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) throws ReflectiveOperationException {
                View card = (View)p.thisObject;
                Object item = entry.invoke(card);
                if (item == null || !(sbn.get(item) instanceof StatusBarNotification n)
                        || !"com.tencent.mm".equals(n.getPackageName())
                        || n.getNotification().extras.getString(TOKEN) == null) return;
                decorate(card);
            }
        };
        XposedBridge.hookAllMethods(row, "onNotificationUpdated", update);
        XposedBridge.hookAllMethods(row, "setHeadsUp", update);
    }

    private void decorate(View view) {
        if (isReply(view) && view instanceof android.widget.TextView label) {
            float d = label.getResources().getDisplayMetrics().density;
            var capsule = new ReplyMotion.Capsule(d, 4, 9);
            int l = label.getPaddingLeft(), t = label.getPaddingTop(), r = label.getPaddingRight(), b = label.getPaddingBottom();
            label.setBackgroundTintList(null);
            label.setBackground(new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(0x33000000), capsule, null));
            label.setPadding(l,t,r,b);
        } else if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) decorate(group.getChildAt(i));
        }
    }

    static boolean isReply(View view) {
        if (inputTag != 0 && view.getTag(inputTag) instanceof RemoteInput[] inputs) {
            for (RemoteInput input : inputs)
                if (input != null && "dev.weliquid.REPLY.text".equals(input.getResultKey())) return true;
        }
        return false;
    }

    private final WeakHashMap<View, java.lang.ref.WeakReference<View>> editors = new WeakHashMap<>();
    private boolean observing;

    // Only accept an acknowledgement from the same WeChat uid for this exact post.
    private static boolean isChildOf(View input, View row) {
        for (View v = input; v != null; v = v.getParent() instanceof View parent ? parent : null)
            if (v == row) return true;
        return false;
    }

    private void observeFinish(View card, View editor) {
        if (android.os.Build.VERSION.SDK_INT < 34) return;
        editors.put(card, new java.lang.ref.WeakReference<>(editor));
        if (observing) return;
        try {
            Method reset = editor.getClass().getDeclaredMethod("onNotificationUpdateOrReset");
            Method canDismiss = row.getDeclaredMethod("canViewBeDismissed");
            Method dismiss = row.getDeclaredMethod("performDismiss", boolean.class);
            reset.setAccessible(true); canDismiss.setAccessible(true); dismiss.setAccessible(true);
            card.getContext().getApplicationContext().registerReceiver(new android.content.BroadcastReceiver() {
                @Override public void onReceive(android.content.Context context, android.content.Intent intent) {
                    if (!"com.tencent.mm".equals(getSentFromPackage())) return;
                    String token = intent.getStringExtra(TOKEN);
                    if (token == null) return;
                    for (View v : new java.util.ArrayList<>(editors.keySet())) {
                        if (v == null || !v.isAttachedToWindow()) continue;
                        try {
                            Object item = entry.invoke(v);
                            if (item == null || !(sbn.get(item) instanceof StatusBarNotification n)
                                    || n.getUid() != getSentFromUid() || !"com.tencent.mm".equals(n.getPackageName())
                                    || !token.equals(n.getNotification().extras.getString(TOKEN))
                                    || !n.isClearable() || (n.getNotification().flags & android.app.Notification.FLAG_GROUP_SUMMARY) != 0) continue;
                            var ref = editors.remove(v);
                            View input = ref == null ? null : ref.get();
                            if (input != null && input.isAttachedToWindow() && v instanceof ViewGroup && isChildOf(input, v)) {
                                input.clearFocus();
                                reset.invoke(input);
                            }
                            if (entry.invoke(v) == item && sbn.get(item) == n && (boolean)canDismiss.invoke(v))
                                dismiss.invoke(v, false);
                            return;
                        } catch (ReflectiveOperationException | RuntimeException error) { XposedBridge.log(error); }
                    }
                }
            }, new android.content.IntentFilter("dev.weliquid.REPLY.finished"), android.content.Context.RECEIVER_EXPORTED);
            observing = true;
        } catch (ReflectiveOperationException | RuntimeException error) { XposedBridge.log(error); }
    }

    private void installEditor(ClassLoader loader) throws ReflectiveOperationException {
        Class<?> editor = loader.loadClass("com.android.systemui.statusbar.policy.RemoteInputView");
        Field source = editor.getDeclaredField("mSbn"), send = editor.getDeclaredField("mSendButton"),
                field = editor.getDeclaredField("mEditText"), owner = editor.getDeclaredField("mRow"),
                content = editor.getDeclaredField("mContentView");
        for (Field f : new Field[]{source, send, field, owner, content}) f.setAccessible(true);
        WeakHashMap<View, java.lang.ref.WeakReference<ReplyMotion>> active = new WeakHashMap<>();
        XC_MethodHook reset = new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                var ref = active.remove(p.thisObject);
                ReplyMotion style = ref == null ? null : ref.get();
                if (style != null) style.restore();
            }
        };
        for (String name : new String[]{"onDefocus", "onDetachedFromWindow", "reset"})
            XposedBridge.hookAllMethods(editor, name, reset);
        XposedBridge.hookAllMethods(editor, "focus", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) throws ReflectiveOperationException {
                View host = (View)p.thisObject;
                var old = active.remove(host);
                ReplyMotion prior = old == null ? null : old.get();
                if (prior != null) prior.restore();
                if (p.hasThrowable() || !(send.get(host) instanceof ImageButton button)
                        || !(field.get(host) instanceof EditText text) || !(owner.get(host) instanceof View card)
                        || !(content.get(host) instanceof View panel)
                        || !(source.get(host) instanceof StatusBarNotification n)
                        || !"com.tencent.mm".equals(n.getPackageName()) || n.getNotification().extras.getString(TOKEN) == null) return;
                observeFinish(card, host);
                boolean pulled = Boolean.TRUE.equals(pullOpen.remove(card));
                ReplyMotion style = new ReplyMotion(host, panel, text, button);
                active.put(host, new java.lang.ref.WeakReference<>(style));
                style.start(card, origins.remove(card), pulled, headsUp.getBoolean(card) || (boolean)isPinned.invoke(card),
                        (n.getNotification().extras.getInt("dev.weliquid.REPLY.gestures",0) & 4) != 0);
            }
        });
    }

    private View button(View view, boolean visible) {
        if (visible && !view.isShown()) return null;
        if (view.isEnabled() && view.hasOnClickListeners() && isReply(view)) return view;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            View found = button(group.getChildAt(i), visible);
            if (found != null) return found;
        }
        return null;
    }

    private boolean open(View v, Target t, boolean pulled) throws ReflectiveOperationException {
        if (!v.isAttachedToWindow() || !t.equals(target(v))) return false;
        if (v.findFocus() instanceof EditText || t.token.equals(opening.get(v))) return true;
        if (button(v, false) == null) return false;
        BannerReplyMotion.ButtonFrame origin = BannerReplyMotion.capture(v, button(v, true));
        if (origin != null) origins.put(v, origin);
        boolean pinned = (boolean) isPinned.invoke(v);
        boolean expanded = pinned && !expandedPinned.getBoolean(v);
        if (expanded) {
            expandedPinned.setBoolean(v, true);
            try { heightChanged.invoke(v, "WeLiquid.quickReply", true); }
            catch (ReflectiveOperationException error) { expandedPinned.setBoolean(v, false); throw error; }
        } else if (!pinned) expand.invoke(v, true);
        opening.put(v, t.token);
        pullOpen.put(v, pulled);
        v.postOnAnimation(() -> activate(v, t, 14, expanded));
        return true;
    }

    private void activate(View v, Target t, int remaining, boolean expanded) {
        if (!t.token.equals(opening.get(v))) return;
        try {
            if (v.isAttachedToWindow() && t.equals(target(v)) && !(v.findFocus() instanceof EditText)) {
                View action = button(v, true);
                if (action != null) {
                    if (!origins.containsKey(v)) origins.put(v, BannerReplyMotion.capture(v, action));
                    if (action.performClick()) {
                        opening.remove(v);
                        v.postDelayed(() -> {
                            if (!opening.containsKey(v)) { origins.remove(v); pullOpen.remove(v); }
                        }, 1000);
                        return;
                    }
                }
                if (remaining > 0) {
                    v.postOnAnimation(() -> activate(v, t, remaining - 1, expanded));
                    return;
                } else if (expanded && (boolean) isPinned.invoke(v)) {
                    expandedPinned.setBoolean(v, false);
                    heightChanged.invoke(v, "WeLiquid.quickReply", true);
                }
            }
        } catch (ReflectiveOperationException | RuntimeException error) { XposedBridge.log(error); }
        opening.remove(v);
        origins.remove(v);
        pullOpen.remove(v);
    }
}
