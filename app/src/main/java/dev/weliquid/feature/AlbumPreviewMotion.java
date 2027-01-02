package dev.weliquid.feature;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.ActivityOptions;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.RenderNode;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.PathInterpolator;
import android.widget.ImageView;

import java.lang.ref.WeakReference;

import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedBridge;
import dev.weliquid.xposed.XposedHelpers;

final class AlbumPreviewMotion {
    private static final String ALBUM = "com.tencent.mm.plugin.gallery.ui.AlbumPreviewUI";
    private static final String PREVIEW = "com.tencent.mm.plugin.gallery.ui.ImagePreviewUI";
    private static final int MOTION = 0x7e031033;
    private static final int GRID = 0x7f094643, TILE = 0x7f0959be, IMAGE = 0x7f094656;
    private static Origin pending;

    private record Origin(WeakReference<ViewGroup> grid, WeakReference<View> tile, int task, long time) {}

    static void hook() {
        XposedHelpers.findAndHookMethod(Activity.class, "startActivityForResult", Intent.class, int.class, Bundle.class,
                new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                if (!(param.thisObject instanceof Activity album) || !ALBUM.equals(album.getClass().getName())
                        || !(param.args[0] instanceof Intent intent) || intent.getComponent() == null
                        || !PREVIEW.equals(intent.getComponent().getClassName())) return;
                pending = origin(album);
                if (pending == null) return;
                param.setObjectExtra("albumOrigin", pending);
                Bundle options = param.args[2] instanceof Bundle original ? new Bundle(original) : new Bundle();
                options.putAll(ActivityOptions.makeCustomAnimation(album, 0, 0).toBundle());
                param.args[2] = options;
            }

            @Override protected void afterHookedMethod(MethodHookParam param) {
                if (pending == null || param.getObjectExtra("albumOrigin") != pending) return;
                if (param.hasThrowable()) pending = null;
                else ((Activity) param.thisObject).overridePendingTransition(0, 0);
            }
        });
        XposedHelpers.findAndHookMethod(Activity.class, "finish", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                if (!(param.thisObject instanceof Activity preview) || !PREVIEW.equals(preview.getClass().getName())
                        || preview.isFinishing() || preview.isDestroyed()) return;
                View decor = preview.getWindow().peekDecorView();
                if (decor != null && decor.getTag(MOTION) instanceof AlbumPreviewMotion motion
                        && motion.close(preview, param.method)) param.setResult(null);
            }
        });
    }

    private static Origin origin(Activity album) {
        View root = album.getWindow().peekDecorView();
        if (root == null || !Boolean.TRUE.equals(root.getTag(ChatAlbumSheet.CHAT_GRID))
                || !ValueAnimator.areAnimatorsEnabled() || !(root.findViewById(GRID) instanceof ViewGroup grid)) return null;
        SheetMotion.Touch touch = SheetMotion.takeTouch(root);
        if (touch == null || SystemClock.uptimeMillis() - touch.time() > 850) return null;
        Rect bounds = new Rect();
        if (!grid.getGlobalVisibleRect(bounds) || !bounds.contains((int) touch.x(), (int) touch.y())) return null;
        for (int index = 0; index < grid.getChildCount(); index++) {
            View tile = grid.getChildAt(index);
            if (tile.getId() != TILE || !tile.getGlobalVisibleRect(bounds)
                    || !bounds.contains((int) touch.x(), (int) touch.y())) continue;
            View strip = tile.findViewById(0x7f096c8d);
            if (strip != null && strip.isShown()) return null;
            return new Origin(new WeakReference<>(grid), new WeakReference<>(tile), album.getTaskId(), touch.time());
        }
        return null;
    }

    static AlbumPreviewMotion begin(Activity preview) {
        Origin start = pending;
        pending = null;
        if (start == null || start.task() != preview.getTaskId() || SystemClock.uptimeMillis() - start.time() > 2500
                || start.tile().get() == null || !preview.setTranslucent(true)) return null;
        Window window = preview.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setDimAmount(0f);
        preview.overridePendingTransition(0, 0);
        if (Build.VERSION.SDK_INT >= 34) {
            preview.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN, 0, 0);
            preview.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, 0, 0);
        }
        AlbumPreviewMotion motion = new AlbumPreviewMotion(start, (ViewGroup) window.getDecorView());
        motion.decor.setTag(MOTION, motion);
        return motion;
    }

    private final Origin origin;
    private final ViewGroup decor;
    private final Rect from = new Rect(), clip = new Rect();
    private final Matrix transform = new Matrix();
    private final int[] location = new int[2];
    private View page, pager, header;
    private Rect originalClip;
    private View cover;
    private ValueAnimator animator;
    private int firstItem = -1;
    private float progress;
    private boolean closing, disposed;

    private AlbumPreviewMotion(Origin origin, ViewGroup decor) {
        this.origin = origin;
        this.decor = decor;
    }

    void ready(View pager, View toolbar) {
        if (disposed || page != null || pager == null || pager.getWidth() == 0) return;
        this.pager = pager;
        View child = pager;
        while (child.getParent() instanceof View parent && parent != decor) child = parent;
        if (child.getParent() != decor || child.getWidth() <= 0 || child.getHeight() <= 0) return;
        page = child;
        if (toolbar != null && toolbar.getParent() instanceof View container && container.getId() == 0x7f0900d5)
            header = container;
        originalClip = child.getClipBounds();
        firstItem = currentItem();
        if (!target(origin.tile().get())) { dispose(); return; }
        render(0f);
        animate(1f, 290, null);
    }

    private int currentItem() {
        try { return ((Number) XposedHelpers.callMethod(pager, "getCurrentItem")).intValue(); }
        catch (RuntimeException | LinkageError | XposedHelpers.InvocationTargetError ignored) { return -1; }
    }

    private View destination() {
        ViewGroup grid = origin.grid().get();
        View tile = origin.tile().get();
        if (grid == null || tile == null || tile.getParent() != grid) return null;
        int current = currentItem();
        if (current < 0 || firstItem < 0 || current == firstItem) return tile;
        int direction = current > firstItem ? 1 : -1;
        int remaining = Math.abs(current - firstItem);
        for (int index = grid.indexOfChild(tile) + direction; index >= 0 && index < grid.getChildCount(); index += direction) {
            View item = grid.getChildAt(index);
            if (item.getId() == TILE && --remaining == 0) return item;
        }
        return null;
    }

    private boolean target(View tile) {
        if (tile == null || !tile.isAttachedToWindow() || !(tile.findViewById(IMAGE) instanceof ImageView image)
                || !image.isShown() || image.getWidth() == 0 || image.getHeight() == 0) return false;
        image.getLocationOnScreen(location);
        from.set(location[0], location[1], location[0] + image.getWidth(), location[1] + image.getHeight());
        decor.getLocationOnScreen(location);
        from.offset(-location[0], -location[1]);
        if (!from.intersects(0, 0, decor.getWidth(), decor.getHeight())) return false;
        if (image.getDrawable() != null && decor.isHardwareAccelerated()) {
            RenderNode snapshot = new RenderNode("Album thumbnail");
            snapshot.setPosition(0, 0, from.width(), from.height());
            try { image.draw(snapshot.beginRecording()); }
            finally { snapshot.endRecording(); }
            cover = new View(decor.getContext()) {
                @Override protected void onDraw(android.graphics.Canvas canvas) {
                    if (!canvas.isHardwareAccelerated()) return;
                    float scale = Math.max((float) getWidth() / snapshot.getWidth(), (float) getHeight() / snapshot.getHeight());
                    int saved = canvas.save();
                    canvas.translate((getWidth() - snapshot.getWidth() * scale) * .5f,
                            (getHeight() - snapshot.getHeight() * scale) * .5f);
                    canvas.scale(scale, scale);
                    canvas.drawRenderNode(snapshot);
                    canvas.restoreToCount(saved);
                }
            };
            decor.getOverlay().add(cover);
        }
        return true;
    }

    private void render(float value) {
        progress = value;
        int width = page.getWidth(), height = page.getHeight();
        float scale = value + (1f - value) * from.width() / width;
        float left = from.left * (1f - value), top = from.top * (1f - value);
        float visibleHeight = from.height() + (height - from.height()) * value;
        int inset = Math.max(0, Math.round((height - visibleHeight / scale) * .5f));
        clip.set(0, inset, width, height - inset);
        transform.setScale(scale, scale);
        transform.postTranslate(left - page.getLeft() * (1f - value), top - inset * scale - page.getTop() * (1f - value));
        page.setAnimationMatrix(transform);
        page.setClipBounds(clip);
        float controls = Math.max(0f, (value - .55f) / .45f);
        if (header != null) header.setAlpha(controls);
        if (cover != null) {
            cover.layout(Math.round(left), Math.round(top), Math.round(left + width * scale), Math.round(top + visibleHeight));
            cover.setAlpha(Math.max(0f, 1f - value * 2.5f));
        }
    }

    private boolean close(Activity preview, java.lang.reflect.Member finish) {
        if (closing) return true;
        if (page == null || disposed || !decor.hasWindowFocus() || !page.isAttachedToWindow()
                || !ValueAnimator.areAnimatorsEnabled()) return false;
        if (animator == null && !target(destination())) return false;
        closing = true;
        animate(0f, Math.max(90, Math.round(progress * 245)), () -> {
            decor.setTag(MOTION, null);
            if (!preview.isDestroyed() && !preview.isFinishing()) {
                try { XposedBridge.invokeOriginalMethod(finish, preview, null); }
                catch (Throwable unavailable) { preview.finish(); }
                preview.overridePendingTransition(0, 0);
            }
        });
        return true;
    }

    private void animate(float end, int duration, Runnable finish) {
        cancel();
        animator = ValueAnimator.ofFloat(progress, end);
        animator.setDuration(duration);
        animator.setInterpolator(new PathInterpolator(.2f, .78f, .22f, 1f));
        animator.addUpdateListener(animation -> render((float) animation.getAnimatedValue()));
        animator.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                animator = null;
                if (finish != null) finish.run();
                else restore();
            }
        });
        animator.start();
    }

    private void cancel() {
        if (animator == null) return;
        animator.removeAllListeners();
        animator.cancel();
        animator = null;
    }

    private void restore() {
        if (page != null) {
            page.setAnimationMatrix(null);
            page.setClipBounds(originalClip);
        }
        if (header != null) header.setAlpha(1f);
        if (cover != null) decor.getOverlay().remove(cover);
        cover = null;
    }

    void dispose() {
        disposed = true;
        decor.setTag(MOTION, null);
        cancel();
        restore();
    }
}
