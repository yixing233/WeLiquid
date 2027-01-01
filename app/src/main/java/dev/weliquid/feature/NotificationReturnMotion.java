package dev.weliquid.feature;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RecordingCanvas;
import android.graphics.Rect;
import android.graphics.RenderNode;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowManager;

import java.lang.ref.WeakReference;

import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedBridge;

/** ChattingMainUI returns to LauncherUI with CLEAR_TOP, without closeChatting(). */
final class NotificationReturnMotion extends Drawable implements Runnable, ViewTreeObserver.OnPreDrawListener {
    private static final String CHAT = "com.tencent.mm.ui.chatting.variants.ChattingMainUI";
    private static final String HOME = "com.tencent.mm.ui.LauncherUI";
    private static final int CHAT_LAYOUT = 0x7f090f4b;
    private static WeakReference<NotificationReturnMotion> pending = new WeakReference<>(null);
    private static WeakReference<ConversationOpenMotion.Transition> drag = new WeakReference<>(null);
    private static WeakReference<View> dragging = new WeakReference<>(null);

    private final RenderNode frame = new RenderNode("WeLiquid-notification-return");
    private final int task;
    private final String identity;
    private final Handler handler;
    private final WeakReference<Activity> source;
    private ViewGroup home;
    private ViewTreeObserver observer;
    private final Rect bounds = new Rect();
    private final Path mask = new Path();
    private Rect destination;
    private float radius, scale, left;
    private ValueAnimator clock;
    private ConversationOpenMotion.Card card;

    static void init(ClassLoader loader) {
        try {
            Class<?> chat = Class.forName("com.tencent.mm.ui.chatting.ChattingUI", false, loader);
            Class<?> launcher = Class.forName(HOME, false, loader);
            XC_MethodHook exit = new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    if (param.args.length != 0 && (!(param.args[0] instanceof Intent intent)
                            || intent.getComponent() == null || !HOME.equals(intent.getComponent().getClassName())
                            || (intent.getFlags() & Intent.FLAG_ACTIVITY_CLEAR_TOP) == 0)) return;
                    capture((Activity) param.thisObject);
                }

                @Override protected void afterHookedMethod(MethodHookParam param) {
                    Activity owner = (Activity) param.thisObject;
                    NotificationReturnMotion exit = pending.get();
                    if (exit != null && exit.source.get() == owner) {
                        if (param.hasThrowable()) exit.run();
                        else owner.overridePendingTransition(0, 0);
                    }
                }
            };
            XposedBridge.hookAllMethods(chat, "startActivityForResult", exit);
            XposedBridge.hookAllMethods(chat, "finish", exit);
            // goBackImpl may set the slide once more after startActivity has returned.
            XposedBridge.hookAllMethods(chat, "onPause", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    Activity owner = (Activity) param.thisObject;
                    NotificationReturnMotion exit = pending.get();
                    if (exit != null && exit.source.get() == owner) owner.overridePendingTransition(0, 0);
                }
            });
            XposedBridge.hookAllMethods(launcher, "onResume", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    NotificationReturnMotion exit = pending.get();
                    if (exit != null && !param.hasThrowable()) exit.resume((Activity) param.thisObject);
                }
            });
            XposedBridge.hookAllMethods(launcher, "onPause", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    NotificationReturnMotion exit = pending.get();
                    if (exit != null && exit.home != null) exit.run();
                }
            });
        } catch (ReflectiveOperationException | RuntimeException ignored) { }
    }

    private static boolean eligible(Activity activity, View window) {
        if (!ConversationReturnMotion.enabled() || activity == null || !CHAT.equals(activity.getClass().getName())
                || activity.isDestroyed() || window == null || !window.isShown() || !window.isHardwareAccelerated()
                || !ValueAnimator.areAnimatorsEnabled() || activity.getIntent() == null
                || (activity.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE) != 0)
            return false;
        View chat = window.findViewById(CHAT_LAYOUT);
        return chat != null && chat.isShown() && chat.getWidth() == window.getWidth()
                && chat.getHeight() >= window.getHeight() * .75f;
    }

    static void swipe(View child, View target) {
        if (dragging.get() == child) {
            ConversationOpenMotion.Transition active = drag.get();
            if (active != null && active.followSwipe()) return;
            dragging.clear();
            drag.clear();
        }
        if (child.getLeft() <= 0) return;
        Activity owner = ChatEntrySupport.activity(target);
        View window = target.getRootView();
        if (!eligible(owner, window) || child.findViewById(CHAT_LAYOUT) == null
                || target.getWidth() != window.getWidth() || target.getHeight() < window.getHeight() * .85f) return;
        View list = ConversationListBridge.currentList();
        Activity launcher = list == null ? null : ChatEntrySupport.activity(list);
        View destination = launcher != null && HOME.equals(launcher.getClass().getName())
                && launcher.getTaskId() == owner.getTaskId() ? list.getRootView() : null;
        ConversationOpenMotion.Transition active = ConversationReturnMotion.notification(target,
                owner.getIntent().getStringExtra("Chat_User")).begin(child, target, null, destination);
        if (active != null && active.followSwipe()) {
            drag = new WeakReference<>(active);
            dragging = new WeakReference<>(child);
        }
    }

    private static void capture(Activity owner) {
        NotificationReturnMotion previous = pending.get();
        if (!ConversationReturnMotion.enabled() || !CHAT.equals(owner.getClass().getName())
                || owner.getWindow() == null || (previous != null && previous.source.get() == owner)) return;
        View window = owner.getWindow().peekDecorView();
        View child = dragging.get();
        if (child != null && child.getRootView() == window && child.getLeft() > 0) return;
        if (!eligible(owner, window) || !window.hasWindowFocus() || window.getHandler() == null) return;
        if (previous != null) previous.run();
        try {
            NotificationReturnMotion next = new NotificationReturnMotion(owner, window);
            pending = new WeakReference<>(next);
            // The main queue owns the short handoff even if the source Activity is destroyed.
            if (!next.handler.postDelayed(next, 1200)) next.run();
        } catch (RuntimeException unsupported) { cancel(); }
    }

    private NotificationReturnMotion(Activity owner, View window) {
        source = new WeakReference<>(owner);
        task = owner.getTaskId();
        identity = owner.getIntent().getStringExtra("Chat_User");
        handler = window.getHandler();
        // Record once on the UI thread. No bitmap readback and no chat attached to the home tree.
        frame.setPosition(0, 0, window.getWidth(), window.getHeight());
        RecordingCanvas canvas = frame.beginRecording();
        try { window.draw(canvas); }
        finally { frame.endRecording(); }
    }

    private void resume(Activity activity) {
        if (home != null) return;
        if (activity.getTaskId() != task || activity.getWindow() == null
                || !(activity.getWindow().peekDecorView() instanceof ViewGroup root)) {
            run();
            return;
        }
        home = root;
        observer = home.getViewTreeObserver();
        observer.addOnPreDrawListener(this);
        home.invalidate();
    }

    @Override public boolean onPreDraw() {
        if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(this);
        observer = null;
        if (pending.get() != this || home == null) return true;
        if (!home.isShown() || !home.isHardwareAccelerated() || home.getWidth() != frame.getWidth()
                || home.getHeight() != frame.getHeight() || !frame.hasDisplayList()) {
            run();
            return true;
        }
        try {
            var end = ConversationReturnMotion.notification(home, identity).destination(home, home);
            destination = end.bounds();
            radius = end.radius();
            if (end.row() != null) card = ConversationOpenMotion.Card.capture(end.row(), end.side(), end.gap());
            setBounds(0, 0, frame.getWidth(), frame.getHeight());
            update(1f);
            home.getOverlay().add(this);
            handler.removeCallbacks(this);
            handler.postDelayed(this, 500L + Math.round(ConversationOpenMotion.CLOSE_MS * ValueAnimator.getDurationScale()));
            clock = ValueAnimator.ofFloat(1f, 0f);
            clock.setDuration(ConversationOpenMotion.CLOSE_MS);
            clock.setInterpolator(ConversationOpenMotion.EASE_IN_OUT);
            clock.addUpdateListener(a -> update(1f - a.getAnimatedFraction()));
            clock.addListener(new AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(Animator animation) { run(); }
            });
            clock.start();
        } catch (RuntimeException unsupported) { run(); }
        return true;
    }

    private void update(float time) {
        int w = frame.getWidth(), h = frame.getHeight();
        ConversationOpenMotion.frameAt(bounds, destination, w, h, time);
        float corner = ConversationOpenMotion.cornerAt(radius, w, time);
        mask.rewind();
        mask.addRoundRect(bounds.left, bounds.top, bounds.right, bounds.bottom, corner, corner, Path.Direction.CW);
        scale = ConversationOpenMotion.pageScale(bounds, w, h, time, card != null);
        left = w * (1f - scale) * .5f;
        if (card != null) card.update(bounds, left, w * scale, time);
        invalidateSelf();
    }

    @Override public void draw(Canvas canvas) {
        if (!canvas.isHardwareAccelerated() || !frame.hasDisplayList()) return;
        int save = canvas.save();
        canvas.clipPath(mask);
        canvas.save();
        canvas.translate(left, bounds.top);
        canvas.scale(scale, scale);
        canvas.drawRenderNode(frame);
        canvas.restore();
        if (card != null) card.draw(canvas);
        canvas.restoreToCount(save);
    }

    @Override public void setAlpha(int alpha) { }
    @Override public void setColorFilter(ColorFilter filter) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }

    static void cancel() {
        NotificationReturnMotion exit = pending.get();
        if (exit != null) exit.run();
        ConversationOpenMotion.Transition active = drag.get();
        if (active != null) active.restore();
        drag.clear();
        dragging.clear();
    }

    @Override public void run() {
        if (pending.get() != this) return;
        pending.clear();
        handler.removeCallbacks(this);
        if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(this);
        if (clock != null) clock.cancel();
        if (home != null) home.getOverlay().remove(this);
        if (card != null) card.release();
        frame.discardDisplayList();
    }
}
