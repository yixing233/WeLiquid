package dev.weliquid.feature;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.ActivityOptions;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RecordingCanvas;
import android.graphics.Rect;
import android.graphics.RenderNode;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.view.PixelCopy;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowManager;

import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedBridge;

/** Notifications and conversation folders use separate windows instead of LauncherUI.closeChatting(). */
final class NotificationReturnMotion extends Drawable implements Runnable, ViewTreeObserver.OnPreDrawListener {
    private static final String CHAT = "com.tencent.mm.ui.chatting.variants.ChattingMainUI";
    private static final String HOME = "com.tencent.mm.ui.LauncherUI";
    private static final int CHAT_LAYOUT = 0x7f090f4b;
    private static WeakReference<NotificationReturnMotion> pending = new WeakReference<>(null);
    private static WeakReference<ConversationOpenMotion.Transition> drag = new WeakReference<>(null);
    private static WeakReference<View> dragging = new WeakReference<>(null);
    private static final WeakHashMap<Activity, Folder> folders = new WeakHashMap<>();

    private final RenderNode frame = new RenderNode("WeLiquid-notification-return");
    private final int task;
    private final String identity;
    private final Handler handler;
    private final WeakReference<Activity> source;
    private ViewGroup home;
    private final Rect bounds = new Rect();
    private final Path mask = new Path();
    private Rect destination;
    private float radius;
    private final Matrix pageMatrix = new Matrix();
    private ConversationOpenMotion.Transition windowTransition;
    private ValueAnimator clock;
    private ConversationOpenMotion.Card card;
    private boolean opening;
    private String openingPage;
    private Folder folder;
    private boolean previewHeld;
    private Runnable finishFolder;

    private static final class Folder {
        final ConversationOpenMotion.ActivityLaunch launch;
        final ConversationOpenMotion.Card material;
        final int width, height;
        Bitmap background;
        boolean finishCommitted;

        Folder(View window, ConversationOpenMotion.ActivityLaunch start) {
            launch = start;
            material = start.material();
            width = window.getWidth();
            height = window.getHeight();
        }

        void captureHome(Activity launcher, View window) {
            Handler handler = window.getHandler();
            if (handler == null) return;
            ViewTreeObserver tree = window.getViewTreeObserver();
            Runnable capture = new Runnable() {
                boolean requested;

                @Override public void run() {
                    if (requested) return;
                    requested = true;
                    handler.removeCallbacks(this);
                    if (tree.isAlive()) tree.unregisterFrameCommitCallback(this);
                    if (!window.isAttachedToWindow() || launcher.isDestroyed()
                            || (launcher.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE) != 0) return;
                    try {
                        float ratio = Math.min(1f, 2560f / Math.max(width, height));
                        Bitmap copy = Bitmap.createBitmap(Math.round(width * ratio), Math.round(height * ratio), Bitmap.Config.ARGB_8888);
                        PixelCopy.request(launcher.getWindow(), copy, result -> {
                            if (result == PixelCopy.SUCCESS) background = copy;
                        }, handler);
                    } catch (RuntimeException unavailable) { }
                }
            };
            tree.registerFrameCommitCallback(capture);
            handler.postDelayed(capture, 100);
            window.invalidate();
        }

    }

    static void init(ClassLoader loader) {
        hookConversationPages();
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
                    if (exit != null && exit.folder == null && !param.hasThrowable()) exit.resume((Activity) param.thisObject);
                }
            });
            XposedBridge.hookAllMethods(launcher, "onPause", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    NotificationReturnMotion exit = pending.get();
                    if (exit != null && exit.home != null) exit.run();
                    // Some brand entries route through a Context instead of Activity.startActivityForResult.
                    prepareOpen((Activity) param.thisObject, null);
                }
            });
        } catch (ReflectiveOperationException | RuntimeException ignored) { }
    }

    private static boolean conversationPage(String name) {
        return switch (name) {
            case "com.tencent.mm.plugin.brandservice.ui.flutter.BizFlutterTLFlutterViewActivity",
                    "com.tencent.mm.ui.brandservice.BrandServiceTimelineUI",
                    "com.tencent.mm.ui.conversation.ConvBoxServiceConversationUI" -> true;
            default -> false;
        };
    }

    private static void hookConversationPages() {
        try {
            XposedBridge.hookMethod(Activity.class.getDeclaredMethod("startActivityForResult",
                    Intent.class, int.class, Bundle.class), new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) {
                    if (!ConversationReturnMotion.enabled() || !(p.thisObject instanceof Activity owner)
                            || !HOME.equals(owner.getClass().getName()) || !(p.args[0] instanceof Intent intent)
                            || intent.getComponent() == null || owner.getWindow() == null) return;
                    String page = intent.getComponent().getClassName();
                    if (!conversationPage(page) || !prepareOpen(owner, page)) return;
                    p.setObjectExtra("folderOpen", pending.get());
                    Bundle options = p.args[2] instanceof Bundle original ? new Bundle(original) : new Bundle();
                    options.putAll(ActivityOptions.makeCustomAnimation(owner, 0, 0).toBundle());
                    p.args[2] = options;
                }
                @Override protected void afterHookedMethod(MethodHookParam p) {
                    if (!(p.getObjectExtra("folderOpen") instanceof NotificationReturnMotion entry)) return;
                    if (p.hasThrowable()) entry.run();
                    else ((Activity) p.thisObject).overridePendingTransition(0, 0);
                }
            });
            XposedBridge.hookAllMethods(Activity.class, "onResume", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) {
                    NotificationReturnMotion entry = pending.get();
                    if (entry == null || !entry.opening || entry.home != null) return;
                    Activity owner = (Activity) p.thisObject;
                    String page = owner.getClass().getName();
                    if (p.hasThrowable() || owner.getTaskId() != entry.task || !conversationPage(page)
                            || (entry.openingPage != null && !entry.openingPage.equals(page))) {
                        entry.run();
                        return;
                    }
                    folders.put(owner, entry.folder);
                    entry.openingPage = page;
                    suppressSlide(owner, true);
                    entry.resume(owner);
                }
            });
            XposedBridge.hookMethod(Activity.class.getDeclaredMethod("finish"), new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) {
                    Activity owner = (Activity) p.thisObject;
                    Folder folder = folders.get(owner);
                    if (folder == null || folder.finishCommitted || owner.isFinishing()) return;
                    if (reverseFolder(owner, folder, p)) p.setResult(null);
                    else suppressSlide(owner, false);
                }
                @Override protected void afterHookedMethod(MethodHookParam p) {
                    Activity owner = (Activity) p.thisObject;
                    if (folders.containsKey(owner) && owner.isFinishing()) owner.overridePendingTransition(0, 0);
                }
            });
            // MMActivity can request another slide after super.finish(), even on pause.
            XposedBridge.hookAllMethods(Activity.class, "overridePendingTransition", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) {
                    Activity owner = (Activity) p.thisObject;
                    NotificationReturnMotion entry = pending.get();
                    boolean entering = entry != null && entry.opening && entry.openingPage != null
                            && (entry.source.get() == owner || (entry.home != null && entry.home == owner.getWindow().peekDecorView()));
                    if (entering || closingFolder(owner)) {
                        p.args[0] = 0;
                        p.args[1] = 0;
                    }
                }
            });
            XposedBridge.hookAllMethods(Activity.class, "onPause", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) {
                    Activity owner = (Activity) p.thisObject;
                    NotificationReturnMotion entry = pending.get();
                    if (entry != null && entry.folder != null && entry.home != null
                            && entry.home == owner.getWindow().peekDecorView()) entry.run();
                    if (owner.isFinishing() && closingFolder(owner)) owner.overridePendingTransition(0, 0);
                }
            });
        } catch (ReflectiveOperationException | RuntimeException ignored) { }
    }

    private static boolean closingFolder(Activity owner) {
        if (!folders.containsKey(owner)) return false;
        NotificationReturnMotion exit = pending.get();
        if (owner.isFinishing() || (exit != null && exit.finishFolder != null && exit.home == owner.getWindow().peekDecorView())) return true;
        View child = dragging.get();
        return child != null && child.getLeft() > 0 && child.getRootView() == owner.getWindow().peekDecorView();
    }

    private static void suppressSlide(Activity owner, boolean open) {
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            owner.overrideActivityTransition(open ? Activity.OVERRIDE_TRANSITION_OPEN : Activity.OVERRIDE_TRANSITION_CLOSE, 0, 0);
        }
        if (open) owner.overridePendingTransition(0, 0);
    }

    private static boolean prepareOpen(Activity owner, String page) {
        if (!ConversationReturnMotion.enabled() || pending.get() != null || owner.getWindow() == null
                || (owner.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE) != 0) return false;
        View window = owner.getWindow().peekDecorView();
        if (window == null || !window.isHardwareAccelerated() || window.getHandler() == null) return false;
        var start = ConversationOpenMotion.takeActivityLaunch(window);
        if (start == null) return false;
        try {
            NotificationReturnMotion entry = new NotificationReturnMotion(owner, window, start.identity());
            entry.folder = new Folder(window, start);
            entry.previewHeld = true;
            entry.opening = true;
            entry.openingPage = page;
            pending = new WeakReference<>(entry);
            if (entry.handler.postDelayed(entry, 3500)) return true;
            entry.run();
        } catch (RuntimeException unsupported) {
            NotificationReturnMotion entry = pending.get();
            if (entry != null && entry.source.get() == owner) entry.run();
            else start.releasePreview(window);
        }
        return false;
    }

    private static boolean eligible(Activity activity, View window) {
        if (!ConversationReturnMotion.enabled() || activity == null
                || activity.isDestroyed() || window == null || !window.isShown() || !window.isHardwareAccelerated()
                || !ValueAnimator.areAnimatorsEnabled() || activity.getIntent() == null
                || (activity.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE) != 0)
            return false;
        if (folders.containsKey(activity)) return true;
        if (!CHAT.equals(activity.getClass().getName())) return false;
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
        if (!eligible(owner, window)
                || target.getWidth() != window.getWidth() || target.getHeight() < window.getHeight() * .85f) return;
        Folder folder = folders.get(owner);
        String identity = folder == null ? null : folder.launch.identity();
        if (identity == null) {
            if (child.findViewById(CHAT_LAYOUT) == null) return;
            identity = owner.getIntent().getStringExtra("Chat_User");
        } else if (child.findViewById(CHAT_LAYOUT) != null) {
            // An individual chat can be shown inside the folded conversation window.
            return;
        }
        View list = ConversationListBridge.currentList();
        Activity launcher = list == null ? null : ChatEntrySupport.activity(list);
        View destination = launcher != null && HOME.equals(launcher.getClass().getName())
                && launcher.getTaskId() == owner.getTaskId() ? list.getRootView() : null;
        ConversationOpenMotion.Transition active = ConversationReturnMotion.notification(target, identity)
                .begin(child, target, null, destination);
        if (active != null && folders.containsKey(owner)) active.fadeFolderOnSwipe();
        if (active != null && active.followSwipe()) {
            drag = new WeakReference<>(active);
            dragging = new WeakReference<>(child);
        }
    }

    private static void capture(Activity owner) {
        if (!CHAT.equals(owner.getClass().getName()) || owner.getIntent() == null) return;
        capture(owner, owner.getIntent().getStringExtra("Chat_User"));
    }

    private static void capture(Activity owner, String identity) {
        NotificationReturnMotion previous = pending.get();
        if (!ConversationReturnMotion.enabled()
                || owner.getWindow() == null || (previous != null && previous.source.get() == owner)) return;
        View window = owner.getWindow().peekDecorView();
        View child = dragging.get();
        if (child != null && child.getRootView() == window && child.getLeft() > 0) return;
        if (!eligible(owner, window) || !window.hasWindowFocus() || window.getHandler() == null) return;
        if (previous != null) previous.run();
        try {
            NotificationReturnMotion next = new NotificationReturnMotion(owner, window, identity);
            pending = new WeakReference<>(next);
            // The main queue owns the short handoff even if the source Activity is destroyed.
            if (!next.handler.postDelayed(next, 1200)) next.run();
        } catch (RuntimeException unsupported) { cancel(); }
    }

    private NotificationReturnMotion(Activity owner, View window, String identity) {
        source = new WeakReference<>(owner);
        task = owner.getTaskId();
        this.identity = identity;
        handler = window.getHandler();
        frame.setPosition(0, 0, window.getWidth(), window.getHeight());
        if (folders.containsKey(owner)) return;
        RecordingCanvas canvas = frame.beginRecording();
        try { window.draw(canvas); }
        finally { frame.endRecording(); }
    }

    private static boolean reverseFolder(Activity owner, Folder folder, XC_MethodHook.MethodHookParam p) {
        View window = owner.getWindow().peekDecorView();
        NotificationReturnMotion active = pending.get();
        if (active != null && active.finishFolder != null && active.home == window) return true;
        View child = dragging.get();
        if (!eligible(owner, window) || !window.hasWindowFocus() || window.getHandler() == null
                || folder.width != window.getWidth() || folder.height != window.getHeight()
                || (child != null && child.getRootView() == window && child.getLeft() > 0)) return false;
        var original = p.method;
        Runnable finish = () -> {
            if (folder.finishCommitted || owner.isDestroyed() || owner.isFinishing()) return;
            folder.finishCommitted = true;
            try {
                XposedBridge.invokeOriginalMethod(original, owner, null);
            } catch (XposedBridge.OriginalUnavailable unavailable) {
                owner.finish();
            } catch (Throwable failure) {
                XposedBridge.log(failure);
            }
            if (owner.isFinishing()) {
                owner.overridePendingTransition(0, 0);
                if (folder.background != null && window.isAttachedToWindow()) {
                    var landing = new android.graphics.drawable.BitmapDrawable(window.getResources(), folder.background);
                    landing.setBounds(0, 0, window.getWidth(), window.getHeight());
                    window.getOverlay().add(landing);
                }
            }
        };
        suppressSlide(owner, false);
        if (active != null && active.opening && active.home == window && active.windowTransition != null) {
            // Back during expansion continues from the frame already on screen.
            if (!active.windowTransition.reverse(active)) return false;
            active.finishFolder = finish;
            return true;
        }
        if (folder.background == null || active != null) return false;
        try {
            NotificationReturnMotion exit = new NotificationReturnMotion(owner, window, folder.launch.identity());
            exit.folder = folder;
            exit.finishFolder = finish;
            pending = new WeakReference<>(exit);
            if (!exit.handler.postDelayed(exit, 1200)) {
                pending.clear();
                return false;
            }
            exit.resume(owner);
            return true;
        } catch (RuntimeException unsupported) {
            NotificationReturnMotion exit = pending.get();
            if (exit != null && exit.source.get() == owner) {
                exit.finishFolder = null;
                exit.run();
            }
            return false;
        }
    }

    ConversationOpenMotion.Card returnCard() {
        if (folder.background == null) return null;
        return ConversationOpenMotion.Card.fromLauncher(folder.background, folder.launch.bounds(),
                folder.width, folder.height, home, folder.material);
    }

    private void releasePreview(boolean capture) {
        if (!previewHeld) return;
        previewHeld = false;
        Activity launcher = source.get();
        View window = launcher == null ? null : launcher.getWindow().peekDecorView();
        folder.launch.releasePreview(window);
        if (capture && window != null && window.isAttachedToWindow()) folder.captureHome(launcher, window);
    }

    private void resume(Activity activity) {
        if (home != null) return;
        if (activity.getTaskId() != task || activity.getWindow() == null
                || !(activity.getWindow().getDecorView() instanceof ViewGroup root)) {
            run();
            return;
        }
        home = root;
        home.getViewTreeObserver().addOnPreDrawListener(this);
        home.invalidate();
    }

    @Override public boolean onPreDraw() {
        if (pending.get() != this || home == null) return true;
        home.getViewTreeObserver().removeOnPreDrawListener(this);
        if (!home.isShown() || !home.isHardwareAccelerated() || home.getWidth() != frame.getWidth()
                || home.getHeight() != frame.getHeight()) {
            run();
            return true;
        }
        try {
            if (!frame.hasDisplayList() && (folder == null || folder.background == null)) {
                run();
                return true;
            }
            setBounds(0, 0, frame.getWidth(), frame.getHeight());
            handler.removeCallbacks(this);
            int duration = opening ? ConversationOpenMotion.OPEN_MS : ConversationOpenMotion.CLOSE_MS;
            handler.postDelayed(this, 500L + Math.round(duration * ValueAnimator.getDurationScale()));
            if (folder != null) {
                releasePreview(true);
                // Transform the content branch only. The decor overlay keeps the
                // home snapshot and rounded mask in screen coordinates.
                View content = home.findViewById(android.R.id.content);
                while (content != null && content.getParent() instanceof View parent && parent != home)
                    content = parent;
                Matrix previous = content == null ? null : content.getAnimationMatrix();
                if (content == null || content.getParent() != home || (previous != null && !previous.isIdentity())) {
                    run();
                    return true;
                }
                var launch = folder.launch;
                var sourceCard = opening ? launch.captureRow() : returnCard();
                home.getOverlay().add(this);
                windowTransition = new ConversationOpenMotion.Transition(content, home, null,
                        launch.bounds(), launch.radius(), !opening, this);
                windowTransition.startWindow(sourceCard, opening ? launch.time() : 0f);
                return true;
            }
            var end = ConversationReturnMotion.notification(home, identity).destination(home, home);
            destination = end.bounds();
            radius = end.radius();
            if (end.row() != null) card = ConversationOpenMotion.Card.capture(end.row(), end.side(), end.gap());
            update(1f);
            home.getOverlay().add(this);
            clock = ValueAnimator.ofFloat(1f, 0f);
            clock.setDuration(duration);
            clock.setInterpolator(ConversationOpenMotion.EASE_IN_OUT);
            clock.addUpdateListener(a -> update((float) a.getAnimatedValue()));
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
        ConversationOpenMotion.transformPage(pageMatrix, bounds, w, h, time, card);
        clipWindow(bounds, ConversationOpenMotion.cornerAt(radius, w, time));
    }

    void clipWindow(Rect rect, float corner) {
        mask.rewind();
        mask.addRoundRect(rect.left, rect.top, rect.right, rect.bottom, corner, corner, Path.Direction.CW);
        invalidateSelf();
    }

    static float folderOpacity(float time) {
        // Hand the last part of the shrink back to the real, translucent home row.
        float t = Math.max(0f, Math.min(1f, time / .14f));
        return t * t * (3f - 2f * t);
    }

    @Override public void draw(Canvas canvas) {
        if (!canvas.isHardwareAccelerated()) return;
        int save = canvas.save();
        if (folder != null) {
            // A SurfaceView can extend beyond its parent's outline. Cover the
            // outside of the shared chat mask with the original home frame.
            canvas.clipOutPath(mask);
            if (folder.background != null) canvas.drawBitmap(folder.background, null, getBounds(), null);
            else canvas.drawRenderNode(frame);
            canvas.restoreToCount(save);
            return;
        }
        canvas.clipPath(mask);
        canvas.save();
        canvas.concat(pageMatrix);
        canvas.drawRenderNode(frame);
        canvas.restore();
        if (card != null) card.draw(canvas);
        canvas.restoreToCount(save);
    }

    @Override public void setAlpha(int alpha) { }
    @Override public void setColorFilter(ColorFilter filter) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }

    static void cancel() {
        folders.clear();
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
        releasePreview(false);
        if (home != null) home.getViewTreeObserver().removeOnPreDrawListener(this);
        if (clock != null) clock.cancel();
        if (windowTransition != null) windowTransition.restore();
        if (home != null) home.getOverlay().remove(this);
        if (card != null) card.release();
        if (finishFolder != null) {
            Runnable finish = finishFolder;
            finishFolder = null;
            finish.run();
        }
        frame.discardDisplayList();
    }
}
