package dev.weliquid.feature;

import android.app.Activity;
import android.app.Dialog;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.animation.PathInterpolator;
import java.lang.ref.WeakReference;
import java.util.WeakHashMap;
import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedBridge;

final class SheetMotion implements ViewTreeObserver.OnPreDrawListener {
    record Touch(float x, float y, long time) {}
    private static final WeakHashMap<View, Touch> touches = new WeakHashMap<>();
    private static final WeakHashMap<Dialog, WeakReference<SheetMotion>> sessions = new WeakHashMap<>();
    private final View panel, decor;
    private final int[] xy = new int[2];
    private final float ax, ay;
    private final int gap;
    private boolean started, closing, done;
    private final boolean animate;

    static void hook() {
        XposedBridge.hookAllMethods(Activity.class, "dispatchTouchEvent", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                if (!(param.args[0] instanceof MotionEvent e)) return;
                int action = e.getActionMasked();
                if (action != MotionEvent.ACTION_DOWN && action != MotionEvent.ACTION_UP) return;
                Activity a = (Activity) param.thisObject;
                if (action == MotionEvent.ACTION_DOWN && a.getClass().getName().equals("com.tencent.mm.plugin.gallery.ui.ImagePreviewUI"))
                    ChatAlbumSheet.endHeaderEntry(a);
                if (action == MotionEvent.ACTION_UP && a.getClass().getName().equals("com.tencent.mm.ui.LauncherUI"))
                    MiniSearchPage.trackEntry(a, e);
                if (!InteractionGlass.menus && !a.getClass().getName().equals("com.tencent.mm.plugin.gallery.ui.AlbumPreviewUI")) return;
                View root = a.getWindow() == null ? null : a.getWindow().peekDecorView();
                if (root != null) touches.put(root, new Touch(e.getX(), e.getY(), e.getEventTime()));
            }
        });
        XposedBridge.hookAllMethods(Dialog.class, "dismiss", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                Dialog d = (Dialog) param.thisObject;
                if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) return;
                WeakReference<SheetMotion> ref = sessions.get(d);
                SheetMotion m = ref == null ? null : ref.get();
                if (m == null || !m.animate || !m.started || m.done || !d.isShowing()
                        || !m.panel.isAttachedToWindow() || !m.decor.hasWindowFocus()) return;
                if (!m.closing) m.exit(d);
                param.setResult(null);
            }
        });
    }

    static Touch takeTouch(View source) { return touches.remove(source); }

    SheetMotion(Dialog dialog, View source, View panel, int gap, int width) {
        this.panel = panel;
        this.gap = gap;
        decor = panel.getRootView();
        Touch t = takeTouch(source);
        boolean recent = t != null && android.os.SystemClock.uptimeMillis() - t.time() < 1500;
        ax = recent ? t.x() : source.getWidth() - gap * 2;
        ay = recent ? t.y() : gap * 4;
        float x = panel.getTranslationX(), y = panel.getTranslationY();
        float px = panel.getPivotX(), py = panel.getPivotY();
        int oldWidth = panel.getLayoutParams().width;
        animate = InteractionGlass.motion && android.animation.ValueAnimator.areAnimatorsEnabled();
        sessions.put(dialog, new WeakReference<>(this));
        panel.getLayoutParams().width = width;
        panel.requestLayout();
        decor.getViewTreeObserver().addOnPreDrawListener(this);
        ActionSheet.onDetach(decor, () -> {
            done = true;
            sessions.remove(dialog);
            if (decor.getViewTreeObserver().isAlive()) decor.getViewTreeObserver().removeOnPreDrawListener(this);
            panel.animate().cancel();
            panel.setScaleX(1); panel.setScaleY(1); panel.setAlpha(1);
            panel.setTranslationX(x); panel.setTranslationY(y);
            panel.setPivotX(px); panel.setPivotY(py);
            panel.getLayoutParams().width = oldWidth;
        });
    }

    @Override public boolean onPreDraw() {
        if (done || !(panel.getParent() instanceof View parent)) return true;
        parent.getLocationInWindow(xy);
        int w = panel.getWidth(), h = panel.getHeight();
        if (w <= 0 || h <= 0) return true;
        int top = gap, bottom = decor.getHeight() - gap;
        if (decor.getRootWindowInsets() != null) {
            android.graphics.Insets bars = decor.getRootWindowInsets().getInsets(android.view.WindowInsets.Type.systemBars());
            top += bars.top; bottom -= bars.bottom;
        }
        float x = Math.max(gap, Math.min(decor.getWidth() - w - gap, ax - w / 2f));
        float y = ay + gap <= bottom - h ? ay + gap : ay - gap - h;
        y = Math.max(top, Math.min(bottom - h, y));
        panel.setTranslationX(x - xy[0] - panel.getLeft() + parent.getScrollX());
        panel.setTranslationY(y - xy[1] - panel.getTop() + parent.getScrollY());
        if (!started) {
            started = true;
            panel.setPivotX(ax - x); panel.setPivotY(ay - y);
            if (animate) {
                panel.setAlpha(0); panel.setScaleX(.12f); panel.setScaleY(.12f);
                panel.animate().alpha(1).scaleX(1).scaleY(1).setDuration(235)
                        .setInterpolator(new PathInterpolator(.18f,.82f,.22f,1f)).start();
            }
        }
        return true;
    }

    private void exit(Dialog dialog) {
        closing = true;
        Runnable finish = () -> {
            if (done) return;
            done = true;
            if (dialog.isShowing()) dialog.dismiss();
        };
        panel.animate().cancel();
        panel.animate().alpha(0).scaleX(.08f).scaleY(.08f).setDuration(155)
                .setInterpolator(new PathInterpolator(.4f,0,.65f,1)).withEndAction(finish).start();
        decor.postDelayed(finish, 220);
    }
}
