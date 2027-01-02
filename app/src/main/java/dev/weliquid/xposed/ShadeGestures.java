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
    private static int inputTag, messageTextId;
    private final WeakHashMap<Object, Pull> pulls = new WeakHashMap<>();
    private record Attempt(Target target, boolean banner) {}
    private final WeakHashMap<View, Attempt> opening = new WeakHashMap<>();
    private final java.util.Set<View> replyRows = java.util.Collections.newSetFromMap(new WeakHashMap<>());
    private final WeakHashMap<View, java.lang.ref.WeakReference<ReplyTextColors>> textColors = new WeakHashMap<>();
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
        try { hooks.installFullReplyTemplates(loader); }
        catch (ReflectiveOperationException | RuntimeException error) { XposedBridge.log(error); }
        try { hooks.installMessageAlignment(loader); }
        catch (ReflectiveOperationException | RuntimeException error) { XposedBridge.log(error); }
        for (String layout : new String[]{"MessagingLayout", "ConversationLayout"}) {
            try { installMemberAvatars(loader.loadClass("com.android.internal.widget." + layout)); }
            catch (ReflectiveOperationException | RuntimeException error) { XposedBridge.log(error); }
        }
        try { hooks.installStatusBarColors(loader); }
        catch (ReflectiveOperationException | RuntimeException error) { XposedBridge.log(error); }
        try { hooks.installRemoteManager(loader); }
        catch (ReflectiveOperationException | RuntimeException error) { XposedBridge.log(error); }
        // Resolve the editor and row lifecycle before intercepting any gestures. A ROM
        // missing those APIs must retain native taps, pulls and long presses.
        hooks.installEditor(loader);
        hooks.installReplyButtons();
        hooks.installBanner(loader);
        try { hooks.installRowAccessibilityGuard(); }
        catch (ReflectiveOperationException | RuntimeException error) { XposedBridge.log(error); }
        try { hooks.installLongPress(); XposedBridge.log("ShadeGestures: row long press installed"); }
        catch (RuntimeException error) { XposedBridge.log(error); }
    }

    private ShadeGestures(ClassLoader loader) throws ReflectiveOperationException {
        messageTextId = Resources.getSystem().getIdentifier("text", "id", "android");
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

    private Method activateExpanded;
    private java.lang.ref.WeakReference<Object> remoteManager = new java.lang.ref.WeakReference<>(null);

    private static boolean hasReply(android.app.Notification notification) {
        if (notification == null || notification.extras.getString(TOKEN) == null || notification.actions == null) return false;
        for (var action : notification.actions) {
            if (action == null || action.getRemoteInputs() == null) continue;
            for (RemoteInput input : action.getRemoteInputs())
                if (input != null && "dev.weliquid.REPLY.text".equals(input.getResultKey())) return true;
        }
        return false;
    }

    private void installFullReplyTemplates(ClassLoader loader) throws ReflectiveOperationException {
        try {
            Class<?> injector = loader.loadClass("com.android.systemui.statusbar.notification.row.NotificationRowContentBinderInjectorImpl");
            Method oneLine = injector.getDeclaredMethod("useOneLine", android.content.Context.class,
                    android.content.Context.class, android.app.Notification.class);
            XposedBridge.hookMethod(oneLine, new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) {
                    if (hasReply((android.app.Notification)p.args[2])) p.setResult(false);
                }
            });
        } catch (ReflectiveOperationException unavailable) { /* The framework template is independent of MIUI. */ }
        // SystemUI recovers the builder from the posted notification. Track only
        // our reply builders, without retaining the notification or private fields.
        var replies = java.util.Collections.synchronizedMap(
                new WeakHashMap<android.app.Notification.Builder, Boolean>());
        Method recover = android.app.Notification.Builder.class.getDeclaredMethod("recoverBuilder",
                android.content.Context.class, android.app.Notification.class);
        Method compact = android.app.Notification.Builder.class.getDeclaredMethod("createCompactHeadsUpContentView");
        XposedBridge.hookMethod(recover, new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                if (p.getResult() instanceof android.app.Notification.Builder builder
                        && hasReply((android.app.Notification)p.args[1])) replies.put(builder, true);
            }
        });
        XposedBridge.hookMethod(compact, new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                if (replies.containsKey(p.thisObject)) {
                    var full = ((android.app.Notification.Builder)p.thisObject).createHeadsUpContentView();
                    if (full != null) p.setResult(full);
                }
            }
        });
    }

    // HyperOS matches old views by text, sender name and time, ignoring Person.icon.
    // Refresh the matched model before the layout picks the first sender for each group.
    private static void installMemberAvatars(Class<?> layout) throws ReflectiveOperationException {
        Class<?> message = android.app.Notification.MessagingStyle.Message.class;
        Method match = layout.getDeclaredMethod("findAndRemoveMatchingMessage", message);
        Method state = match.getReturnType().getDeclaredMethod("getState");
        Method bind = state.getReturnType().getDeclaredMethod("setMessage", message);
        state.setAccessible(true);
        bind.setAccessible(true);
        XposedBridge.hookMethod(match, new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) throws ReflectiveOperationException {
                if (p.getResult() == null || !(p.args[0] instanceof android.app.Notification.MessagingStyle.Message update)
                        || update.getExtras().getString("dev.weliquid.REPLY.member") == null) return;
                bind.invoke(state.invoke(p.getResult()), update);
            }
        });
    }

    private java.util.function.Consumer<View> alignRow;

    // Optional SystemUI-only hook. install() handles unavailable platform methods.
    @android.annotation.SuppressLint("BlockedPrivateApi")
    private void installMessageAlignment(ClassLoader loader) throws ReflectiveOperationException {
        Class<?> group = loader.loadClass("com.android.internal.widget.MessagingGroup");
        Method messages = group.getDeclaredMethod("getMessageContainer");
        Method avatar = group.getDeclaredMethod("getAvatar");
        Method sender = group.getDeclaredMethod("getSenderView");
        Method layout = group.getDeclaredMethod("onLayout", boolean.class, int.class, int.class, int.class, int.class);
        for (Method method : new Method[]{messages, avatar, sender, layout}) method.setAccessible(true);
        alignRow = card -> {
            try {
                alignGroups(card, group, messages, avatar, sender);
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // A vendor template may replace its children during a rebind.
            }
        };
        XposedBridge.hookMethod(layout, new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                View card = (View)p.thisObject;
                while (card != null && !row.isInstance(card)) card = card.getParent() instanceof View parent ? parent : null;
                var ref = card == null ? null : textColors.get(card);
                ReplyTextColors observer = ref == null ? null : ref.get();
                if (observer != null) observer.layoutPending = true;
            }
        });
    }

    private static void alignGroups(View view, Class<?> type, Method messages, Method avatar, Method sender)
            throws ReflectiveOperationException {
        if (!(view instanceof ViewGroup group) || view.getVisibility() == View.GONE) return;
        if (type.isInstance(group)) {
            alignSingleMessage(group, (ViewGroup)messages.invoke(group), (View)avatar.invoke(group), (View)sender.invoke(group));
            return;
        }
        for (int i = 0; i < group.getChildCount(); i++) alignGroups(group.getChildAt(i), type, messages, avatar, sender);
    }

    private static void alignSingleMessage(ViewGroup group, ViewGroup messages, View avatar, View sender) {
        if (messages == null || avatar == null || sender == null || messages.getVisibility() != View.VISIBLE
                || sender.getVisibility() != View.GONE || avatar.getVisibility() != View.VISIBLE
                || messages.getHeight() <= 0) return;
        View line = null;
        for (int i = 0; i < messages.getChildCount(); i++) {
            View child = messages.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) continue;
            if (line != null) return;
            line = child;
        }
        if (line == null || line.getHeight() <= 0 || line.getHeight() >= avatar.getHeight()
                || (line instanceof android.widget.TextView text && text.getLineCount() > 1)) return;
        View content = messages;
        while (content.getParent() instanceof View parent && parent != group) content = parent;
        if (content.getParent() != group) return;
        int available = group.getHeight() - group.getPaddingTop() - group.getPaddingBottom();
        if (content.getHeight() > available) return;
        // Ignore temporary translations from the heads-up expansion animation.
        int shift = (avatar.getHeight() - line.getHeight()) / 2;
        for (View v = avatar; v != group; ) {
            if (v == content || !(v.getParent() instanceof View parent)) return;
            shift += v.getTop();
            v = parent;
        }
        for (View v = line; v != group; v = (View)v.getParent()) shift -= v.getTop();
        // Full-height wrappers have no room to move; center their child instead.
        shift -= moveWithinParent(content, shift);
        if (messages != content) shift -= moveWithinParent(messages, shift);
        moveWithinParent(line, shift);
    }

    private static int moveWithinParent(View child, int shift) {
        if (shift == 0 || !(child.getParent() instanceof View parent)) return 0;
        int min = parent.getPaddingTop() - child.getTop();
        int max = parent.getHeight() - parent.getPaddingBottom() - child.getHeight() - child.getTop();
        int delta = shift > 0 ? Math.max(0, Math.min(max, shift)) : Math.min(0, Math.max(min, shift));
        if (delta != 0) child.offsetTopAndBottom(delta);
        return delta;
    }

    private void installRemoteManager(ClassLoader loader) throws ReflectiveOperationException {
        Class<?> type = loader.loadClass("com.android.systemui.statusbar.NotificationRemoteInputManager");
        activateExpanded = type.getDeclaredMethod("activateRemoteInputOnExpanded", View.class,
                RemoteInput[].class, RemoteInput.class, android.app.PendingIntent.class,
                loader.loadClass("com.android.systemui.statusbar.notification.collection.NotificationEntry$EditedSuggestionInfo"));
        activateExpanded.setAccessible(true);
        XC_MethodHook capture = new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                if (!p.hasThrowable()) remoteManager = new java.lang.ref.WeakReference<>(p.thisObject);
            }
        };
        XposedBridge.hookAllMethods(type, "start", capture);
        XposedBridge.hookAllConstructors(type, capture);
    }

    private void installStatusBarColors(ClassLoader loader) throws ReflectiveOperationException {
        Class<?> dispatcher = loader.loadClass("com.android.systemui.statusbar.phone.DarkIconDispatcherImpl");
        Field tint = dispatcher.getDeclaredField("mIconTint"), name = dispatcher.getDeclaredField("mDumpableName");
        tint.setAccessible(true);
        name.setAccessible(true);
        XC_MethodHook update = new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) throws IllegalAccessException {
                if (p.hasThrowable() || !"DarkIconDispatcherImpl".equals(name.get(p.thisObject))) return;
                ReplyTextColors.foreground = tint.getInt(p.thisObject);
                for (View card : replyRows) if (card != null && card.isAttachedToWindow()) card.invalidate();
            }
        };
        XposedBridge.hookAllConstructors(dispatcher, update);
        XposedBridge.hookMethod(dispatcher.getDeclaredMethod("applyIconTint"), update);
    }

    // Use HyperOS's own activation path (including its lock/profile checks).
    // The expanded RemoteInput is a valid anchor even before the action is laid out.
    private boolean nativeReply(View card, View anchor, Target target) {
        Object manager = remoteManager.get();
        if (manager == null || activateExpanded == null || !isChildOf(anchor, card)) return false;
        try {
            Object item = entry.invoke(card);
            if (item == null || !(sbn.get(item) instanceof StatusBarNotification n)
                    || !"com.tencent.mm".equals(n.getPackageName())
                    || !target.token.equals(n.getNotification().extras.getString(TOKEN))) return false;
            var actions = n.getNotification().actions;
            if (actions == null) return false;
            for (var action : actions) {
                if (action == null || action.actionIntent == null || action.actionIntent.getCreatorUid() != n.getUid()) continue;
                RemoteInput[] inputs = action.getRemoteInputs();
                if (inputs == null) continue;
                for (RemoteInput input : inputs) {
                    if (input != null && "dev.weliquid.REPLY.text".equals(input.getResultKey()))
                        return Boolean.TRUE.equals(activateExpanded.invoke(manager, anchor, inputs, input, action.actionIntent, null));
                }
            }
        } catch (ReflectiveOperationException | RuntimeException error) { XposedBridge.log(error); }
        return false;
    }

    // HyperOS window focus can traverse a temporarily detached RemoteInput.
    // Discard only that row's failed contribution to this window event. Never
    // change the accessibility flags or suppress other events or exceptions.
    private void installRowAccessibilityGuard() throws ReflectiveOperationException {
        Method populate = row.getMethod("dispatchPopulateAccessibilityEvent",
                android.view.accessibility.AccessibilityEvent.class);
        if (!populate.getDeclaringClass().getName().startsWith("com.android.systemui.")) return;
        XposedBridge.hookMethod(populate, new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) throws ReflectiveOperationException {
                if (!(p.getThrowable() instanceof IllegalArgumentException error) || !row.isInstance(p.thisObject)
                        || !"parameter must be a descendant of this view".equals(error.getMessage())
                        || !(p.args[0] instanceof android.view.accessibility.AccessibilityEvent event)
                        || event.getEventType() != android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
                Object item = entry.invoke(p.thisObject);
                if (item == null || !(sbn.get(item) instanceof StatusBarNotification n)
                        || !"com.tencent.mm".equals(n.getPackageName()) || !n.getNotification().extras.containsKey(TOKEN)) return;
                for (StackTraceElement frame : error.getStackTrace()) {
                    if (!"android.view.ViewGroup$ChildListForAccessibility".equals(frame.getClassName())) continue;
                    opening.remove(p.thisObject);
                    p.setResult(false);
                    android.util.Log.w("WeLiquidShade", "skipped stale reply row during window focus");
                    return;
                }
            }
        });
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
    private Method privateLayout, expandedChild, expandedEditor, defocus, editorActive;
    private Field resetting, sending;
    private Field inputField;
    private final WeakHashMap<View, java.lang.ref.WeakReference<View>> banners = new WeakHashMap<>();
    private float shadeDown = Float.NaN;

    // Native defocus preserves the draft. Do not reset or dismiss a pending send.
    private void leaveBanner(View card) {
        opening.remove(card);
        origins.remove(card);
        var ref = banners.remove(card);
        View host = ref == null ? null : ref.get();
        if (host == null || !host.isAttachedToWindow() || !isChildOf(host, card)) return;
        try {
            if (!(inputField.get(host) instanceof EditText edit) || !edit.isEnabled() || !edit.hasFocus()
                    || host.isTemporarilyDetached() || edit.isTemporarilyDetached() || !isChildOf(edit, host)) return;
            var keyboard = edit.getContext().getSystemService(android.view.inputmethod.InputMethodManager.class);
            if (keyboard != null) keyboard.hideSoftInputFromWindow(edit.getWindowToken(), 0);
            defocus.invoke(edit, false);
        } catch (ReflectiveOperationException | RuntimeException error) { XposedBridge.log(error); }
    }
    private final WeakHashMap<View, BannerReplyMotion.ButtonFrame> origins = new WeakHashMap<>();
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

    private View rowAt(View window, MotionEvent e) throws ReflectiveOperationException {
        View list = cachedStack.get();
        if (list == null || list.getRootView() != window.getRootView() || !list.isShown()) {
            list = findStack(window);
            cachedStack = new java.lang.ref.WeakReference<>(list);
        }
        if (list == null || !list.isShown()) return null;
        Object item = hit.invoke(list, e.getRawX(), e.getRawY());
        int[] offset = new int[2];
        window.getRootView().getLocationOnScreen(offset);
        int x = (int)e.getRawX() - offset[0], y = (int)e.getRawY() - offset[1];
        if (item instanceof View v && row.isInstance(v) && contains(v, x, y)) return v;
        // During heads-up translations the stack can miss the visually shifted row.
        if (list instanceof ViewGroup group) for (int i = group.getChildCount() - 1; i >= 0; --i) {
            View card = group.getChildAt(i);
            if (row.isInstance(card) && contains(card, x, y)
                    && (headsUp.getBoolean(card) || (boolean)isPinned.invoke(card)) && target(card) != null) return card;
        }
        return null;
    }

    private boolean contains(View card, int x, int y) throws ReflectiveOperationException {
        Rect bounds = new Rect();
        Point origin = new Point();
        return card.isShown() && card.getAlpha() > 0 && card.getGlobalVisibleRect(bounds, origin)
                && bounds.contains(x, y) && y < origin.y + (int)actual.invoke(card);
    }

    private void rememberTap(View card, MotionEvent event) throws ReflectiveOperationException {
        Object item = entry.invoke(card);
        if (item == null || !(sbn.get(item) instanceof StatusBarNotification shown)
                || !"com.tencent.mm".equals(shown.getPackageName()) || shown.getNotification().extras.getString(TOKEN) == null) return;
        View action = button(card, true);
        Rect hit = new Rect();
        if (action == null || !action.getGlobalVisibleRect(hit)
                || !hit.contains((int)event.getX(), (int)event.getY())) return;
        var frame = BannerReplyMotion.capture(card, action);
        if (frame == null) return;
        origins.put(card, frame);
        card.postDelayed(() -> { if (origins.get(card) == frame) origins.remove(card); }, 1250);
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
                    // Cancel even a not-yet-focused editor before the shade takes over.
                    opening.clear();
                    shadeDown = Float.NaN;
                    if (replyRows.isEmpty() && banners.isEmpty()) return;
                    View v = rowAt(window, e);
                    if (v == null) {
                        if (!banners.isEmpty() && e.getRawY() <= 64 * window.getResources().getDisplayMetrics().density)
                            shadeDown = e.getRawY();
                        return;
                    }
                    // Native taps bypass open(). Save the visible action before HyperOS
                    // swaps templates, even when long-press and pull are disabled.
                    rememberTap(v, e);
                    if (!(boolean)isPinned.invoke(v)) return;
                    Target t = target(v);
                    if (t == null) return;
                    boolean editing = v.findFocus() instanceof EditText input && editorVisible(v, input)
                            && (!(boolean)isPinned.invoke(v) || expandedPinned.getBoolean(v));
                    if (editing && (t.flags & 1) == 0) return;
                    Pull start = new Pull(v, e, t);
                    start.editing = editing;
                    pulls.put(window, start);
                    if (!editing && (t.flags & 2) != 0) {
                        start.hold = () -> {
                            if (pulls.get(window) != start || start.claimed) return;
                            try { start.opened = open(v, t); }
                            catch (ReflectiveOperationException | RuntimeException error) { XposedBridge.log(error); }
                        };
                        v.postDelayed(start.hold, ViewConfiguration.getLongPressTimeout());
                    }
                    p.setResult(true);
                    return;
                }
                if (action == MotionEvent.ACTION_MOVE && !Float.isNaN(shadeDown) && e.getRawY() - shadeDown >
                        ViewConfiguration.get(window.getContext()).getScaledTouchSlop()) {
                    shadeDown = Float.NaN;
                    for (View card : new java.util.ArrayList<>(banners.keySet()))
                        if (card != null && card.getRootView() == window.getRootView()) leaveBanner(card);
                }
                if (pulls.isEmpty()) return;
                Pull pull = pulls.get(window);
                if (pull == null) return;
                float dy = e.getRawY() - pull.y, dx = Math.abs(e.getRawX() - pull.x);
                float d = window.getResources().getDisplayMetrics().density;
                // Fast flicks can arrive as a down/up pair without a MOVE over slop.
                if (!pull.claimed && !pull.opened && !pull.editing && action == MotionEvent.ACTION_UP
                        && (pull.target.flags & 1) != 0 && dy >= 32*d && dy > dx) {
                    pull.stopHold();
                    pull.claimed = true;
                }
                if (!pull.claimed && !pull.opened) {
                    if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_DOWN) {
                        if (action == MotionEvent.ACTION_UP && !pull.editing && !pull.cancelled
                                && Math.max(dx, Math.abs(dy)) <= ViewConfiguration.get(window.getContext()).getScaledTouchSlop()) {
                            View actionView = button(pull.row, true);
                            Rect bounds = new Rect();
                            if (actionView != null && actionView.getGlobalVisibleRect(bounds)
                                    && bounds.contains((int)pull.x, (int)pull.y)
                                    && bounds.contains((int)e.getRawX(), (int)e.getRawY()) && open(pull.row, pull.target)) {
                                clear(window);
                                p.setResult(true);
                                return;
                            }
                        }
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
                    // Reaching max height before the pinned state changes leaves
                    // HyperOS with no height delta to switch out of HEADSUP.
                    int range = pull.limit - pull.height;
                    pull.preview = pull.height + Math.min(range / 2, delta);
                    resize.invoke(pull.row, pull.preview, true);
                }
                if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP) {
                    boolean commit = pull.claimed && !pull.cancelled && action == MotionEvent.ACTION_UP
                            && dy > dx && dy >= 32*d && !pull.editing && pull.target.equals(target(pull.row));
                    try {
                        if (commit && open(pull.row, pull.target)) pull.preview = 0;
                    } finally { clear(window); }
                    if (!pull.claimed || pull.cancelled || action != MotionEvent.ACTION_UP || Math.abs(dy) <= dx
                            || !pull.target.equals(target(pull.row))) return;
                    if (pull.editing && dy <= -32*d && pull.row.findFocus() instanceof EditText input) {
                        opening.remove(pull.row);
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
        if (t != null && (t.flags & 2) != 0 && open(v, t))
            p.setResult(((Method) p.method).getReturnType() == boolean.class ? Boolean.TRUE : null);
    }

    // HyperOS has separate heads-up and expanded action views. Decorate only
    // our RemoteInput action, including the template that is currently hidden.
    private void installReplyButtons() {
        XC_MethodHook update = new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) throws ReflectiveOperationException {
                View card = (View)p.thisObject;
                var reference = textColors.remove(card);
                ReplyTextColors previous = reference == null ? null : reference.get();
                if (previous != null) previous.stop();
                replyRows.remove(card);
                Object item = entry.invoke(card);
                if (item == null || !(sbn.get(item) instanceof StatusBarNotification n)
                        || !"com.tencent.mm".equals(n.getPackageName())
                        || n.getNotification().extras.getString(TOKEN) == null) return;
                replyRows.add(card);
                int surface = ReplyMotion.surface(card);
                Integer foreground = messageColor(card);
                decorate(card, surface, foreground);
                ReplyTextColors colors = new ReplyTextColors(card, () -> {
                    try { return (boolean)isPinned.invoke(card); }
                    catch (ReflectiveOperationException | RuntimeException unavailable) { return false; }
                });
                if (hasReply(n.getNotification())) {
                    if (!n.getNotification().extras.getBoolean(android.app.Notification.EXTRA_IS_GROUP_CONVERSATION))
                        colors.align = alignRow;
                    // SystemUI can replace an action background after binding the heads-up template.
                    colors.checkButton = label -> {
                        if (!isReply(label)) return;
                        if (label.getBackgroundTintList() != null) label.setBackgroundTintList(null);
                        if (label.getBackground() instanceof android.graphics.drawable.RippleDrawable ripple
                                && ripple.getNumberOfLayers() > 0 && ripple.getDrawable(0) instanceof ReplyMotion.Capsule) return;
                        decorate(label, surface, foreground);
                    };
                }
                textColors.put(card, new java.lang.ref.WeakReference<>(colors));
            }
        };
        XposedBridge.hookAllMethods(row, "onNotificationUpdated", update);
        XposedBridge.hookAllMethods(row, "setHeadsUp", update);
    }

    // MessagingStyle uses MessagingTextMessage; compact templates use android:id/text.
    private static Integer messageColor(View view) {
        if (view instanceof android.widget.TextView text && !(view instanceof EditText)
                && ((messageTextId != 0 && view.getId() == messageTextId) || view.getClass().getName().endsWith(".MessagingTextMessage"))
                && text.length() > 0 && !isReply(view)) return text.getCurrentTextColor();
        if (view instanceof ViewGroup group) {
            for (int i = group.getChildCount() - 1; i >= 0; --i) {
                Integer color = messageColor(group.getChildAt(i));
                if (color != null) return color;
            }
        }
        return null;
    }

    private void decorate(View view, int surface, Integer foreground) {
        if (isReply(view) && view instanceof android.widget.TextView label) {
            float d = label.getResources().getDisplayMetrics().density;
            float width = label.getPaint().measureText(label.getText().toString());
            var capsule = ReplyMotion.Capsule.button(d, surface, width, label.getLineHeight());
            int l = label.getPaddingLeft(), t = label.getPaddingTop(), r = label.getPaddingRight(), b = label.getPaddingBottom();
            if (foreground != null) label.setTextColor(foreground);
            label.setBackgroundTintList(null);
            label.setBackground(new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(0x33000000), capsule, null));
            label.setPadding(l,t,r,b);
        } else if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) decorate(group.getChildAt(i), surface, foreground);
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
                            opening.remove(v);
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
        inputField = field;
        defocus = field.getType().getDeclaredMethod("defocusIfNeeded", boolean.class);
        editorActive = editor.getDeclaredMethod("isActive");
        try {
            Field resetFlag = editor.getDeclaredField("mResetting"), sendFlag = editor.getDeclaredField("mSending");
            resetFlag.setAccessible(true);
            sendFlag.setAccessible(true);
            resetting = resetFlag;
            sending = sendFlag;
        } catch (NoSuchFieldException ignored) { /* optional on other ROMs */ }
        privateLayout = row.getDeclaredMethod("getPrivateLayout");
        expandedChild = privateLayout.getReturnType().getDeclaredMethod("getExpandedChild");
        expandedEditor = privateLayout.getReturnType().getDeclaredMethod("getExpandedRemoteInput");
        for (Method m : new Method[]{defocus, editorActive, privateLayout, expandedChild, expandedEditor}) m.setAccessible(true);
        XposedBridge.hookAllMethods(row, "setPinnedStatus", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) throws ReflectiveOperationException {
                View card = (View)p.thisObject;
                var reference = banners.get(card);
                View input = reference == null ? null : reference.get();
                boolean replying = opening.containsKey(card) || input != null && input.isAttachedToWindow()
                        && input.isShown() && input.hasFocus() && isChildOf(input, card);
                p.setObjectExtra(TOKEN, expandedPinned.getBoolean(card) && replying);
            }
            @Override protected void afterHookedMethod(MethodHookParam p) throws ReflectiveOperationException {
                if (!Boolean.TRUE.equals(p.getObjectExtra(TOKEN)) || p.hasThrowable()
                        || !(boolean)isPinned.invoke(p.thisObject) || expandedPinned.getBoolean(p.thisObject)) return;
                expandedPinned.setBoolean(p.thisObject, true);
                heightChanged.invoke(p.thisObject, "WeLiquid.replyRepinned", true);
            }
        });
        XposedBridge.hookAllMethods(row, "setHeadsUp", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) throws ReflectiveOperationException {
                if (Boolean.FALSE.equals(p.args[0]) && headsUp.getBoolean(p.thisObject)) leaveBanner((View)p.thisObject);
            }
        });
        WeakHashMap<View, java.lang.ref.WeakReference<ReplyMotion>> active = new WeakHashMap<>();
        XC_MethodHook reset = new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) throws ReflectiveOperationException {
                if (owner.get(p.thisObject) instanceof View card) {
                    var current = banners.get(card);
                    if (current != null && current.get() == p.thisObject && ((Method)p.method).getName().equals("reset")) opening.remove(card);
                    if (current != null && current.get() == p.thisObject) banners.remove(card);
                }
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
                if (!host.isAttachedToWindow() || !isChildOf(host, card) || !text.hasFocus()) return;
                boolean banner = headsUp.getBoolean(card) || (boolean)isPinned.invoke(card);
                if (banner) banners.put(card, new java.lang.ref.WeakReference<>(host));
                else banners.remove(card);
                observeFinish(card, host);
                opening.remove(card);
                ReplyMotion style = new ReplyMotion(host, panel, text, button, ReplyMotion.surface(card), messageColor(card));
                active.put(host, new java.lang.ref.WeakReference<>(style));
                style.start(card, origins.remove(card), banner,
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

    private boolean open(View v, Target t) throws ReflectiveOperationException {
        if (!v.isAttachedToWindow() || !t.equals(target(v)) || expandedEditor == null) return false;
        boolean pinned = (boolean)isPinned.invoke(v);
        if (!pinned && headsUp.getBoolean(v)) return false;
        if (v.findFocus() instanceof EditText input && editorVisible(v, input)
                && (!pinned || expandedPinned.getBoolean(v))) return true;
        var origin = BannerReplyMotion.capture(v, button(v, true));
        if (origin != null) origins.put(v, origin);
        // Let SystemUI switch templates first. Calling activateRemoteInputOnExpanded
        // on a compact view can leave an uncancellable expanded-visible listener.
        if (pinned) {
            boolean previous = expandedPinned.getBoolean(v);
            expandedPinned.setBoolean(v, true);
            try {
                heightChanged.invoke(v, "WeLiquid.quickReply", true);
            } catch (ReflectiveOperationException | RuntimeException failure) {
                expandedPinned.setBoolean(v, previous);
                throw failure;
            }
        } else expand.invoke(v, true);
        Attempt attempt = new Attempt(t, pinned);
        opening.put(v, attempt);
        v.postOnAnimation(() -> awaitExpanded(v, attempt, 0));
        return true;
    }

    private boolean editorVisible(View card, EditText input) throws ReflectiveOperationException {
        Rect visible = new Rect();
        if (!input.isShown() || input.getWidth() == 0 || !input.getGlobalVisibleRect(visible)
                || visible.height() < input.getHeight() / 2) return false;
        int[] pos = new int[2];
        for (View v = input; v != null && v != card; v = v.getParent() instanceof View p ? p : null)
            if (v.getAlpha() <= 0f) return false;
        card.getLocationInWindow(pos);
        return visible.centerY() < pos[1] + (int)actual.invoke(card);
    }

    // Wait for layout, never retry a dispatched reply. The old heads-up and
    // expanded templates can both be attached during an arrow collapse.
    private void awaitExpanded(View card, Attempt attempt, int step) {
        if (opening.get(card) != attempt) return;
        boolean waiting = false;
        try {
            if (!card.isAttachedToWindow() || card.isTemporarilyDetached()
                    || !attempt.target.equals(target(card)) || (boolean)isPinned.invoke(card) != attempt.banner
                    || (attempt.banner && !expandedPinned.getBoolean(card))) return;
            if (card.findFocus() instanceof EditText input && editorVisible(card, input)) return;
            if (!(privateLayout.invoke(card) instanceof View layout) || !isChildOf(layout, card)) return;
            View child = (View) expandedChild.invoke(layout);
            View editor = (View) expandedEditor.invoke(layout);
            // Match ShadeReply: a hidden editor need not be enabled or measured
            // until SystemUI activates it. Only use the current expanded template.
            boolean attached = child != null && child.isShown() && !child.isTemporarilyDetached()
                    && isChildOf(child, layout) && editor != null && editor.isAttachedToWindow()
                    && !editor.isTemporarilyDetached() && isChildOf(editor, child)
                    && inputField.get(editor) instanceof EditText field && field.isAttachedToWindow()
                    && !field.isTemporarilyDetached() && isChildOf(field, editor);
            boolean busy = attached && resetting != null && (resetting.getBoolean(editor)
                    || (editor.isShown() && sending.getBoolean(editor)));
            if (attached && !busy && !(boolean) editorActive.invoke(editor)) {
                View focus = card.findFocus();
                boolean otherEditor = focus instanceof EditText && !isChildOf(focus, editor) && focus.isShown();
                View action = button(child, true);
                boolean ready = action != null && action.isAttachedToWindow() && !action.isTemporarilyDetached();
                boolean direct = remoteManager.get() != null;
                // HyperOS always resolves the tag inside getExpandedChild().
                boolean matches = editor.getTag() != null && child.findViewWithTag(editor.getTag()) == editor;
                if (!otherEditor && (direct ? matches : ready)) {
                    opening.remove(card);
                    boolean accepted = direct ? nativeReply(card, ready ? action : editor, attempt.target)
                            : action.performClick();
                    android.util.Log.i("WeLiquidShade", "reply dispatched: accepted=" + accepted
                            + " direct=" + direct + " step=" + step);
                    return;
                }
            }
            if (step < 24) {
                waiting = card.postDelayed(() -> awaitExpanded(card, attempt, step + 1), 24);
                return;
            }
            android.util.Log.w("WeLiquidShade", "expanded editor not ready: attached=" + attached + " busy=" + busy
                    + " shown=" + (child != null && child.isShown()) + " focused=" + (card.findFocus() instanceof EditText)
                    + " editor=" + (editor != null && editor.isAttachedToWindow()));
        } catch (ReflectiveOperationException | RuntimeException error) { XposedBridge.log(error); }
        finally {
            if (!waiting && opening.get(card) == attempt) opening.remove(card);
        }
    }
}
