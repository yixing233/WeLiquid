package dev.weliquid.feature;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.PixelCopy;
import android.view.View;
import java.util.List;

/** Only the home action capsules, while the native toolbar is empty during a tab swipe. */
final class HomeActionPreview {
    private Bitmap frame;
    private Path clip;
    private long expires;
    private int generation;
    private boolean pending;
    private long next;
    boolean hasLeft;
    boolean visible;

    void clear() {
        generation++;
        frame = null;
        clip = null;
        expires = 0;
        visible = pending = false;
        next = 0;
    }

    void remember(Activity activity, View toolbar, View pager, RectF left, List<RectF> buttons) {
        if (pending || active() || activity == null || pager == null || buttons.size() != 2
                || !toolbar.hasWindowFocus() || !toolbar.isShown() || toolbar.getAlpha() < .99f
                || toolbar.getTransitionAlpha() < .99f || toolbar.isLayoutRequested()) return;
        int w = toolbar.getWidth(), h = toolbar.getHeight(), page = pager.getScrollX();
        if (w <= 0 || h <= 0 || h > w / 2 || pager.getWidth() != w || page < 0 || page > 2*w || page % w != 0) return;
        long now = android.os.SystemClock.uptimeMillis();
        if (now < next) return;
        next = now + 1200;
        int[] at = new int[2];
        toolbar.getLocationInWindow(at);
        if (at[0] != 0 || at[1] < 0 || at[1] > h * 2) return;
        Path mask = new Path();
        boolean includeLeft = !left.isEmpty();
        if (includeLeft) capsule(mask, left);
        for (RectF b : buttons) capsule(mask, b);
        int id = generation;
        pending = true;
        // Copy completed pixels once after layout. Never draw a toolbar into its own backdrop.
        toolbar.postOnAnimation(() -> {
            if (generation != id) return;
            if (active() || !toolbar.isShown() || !toolbar.hasWindowFocus() || pager.getScrollX() != page
                    || activity.isDestroyed() || ChatWindowInsetsCoordinator.isTopOwned(activity.getWindow())) {
                pending = false;
                return;
            }
            try {
                Bitmap copy = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                PixelCopy.request(activity.getWindow(), new Rect(0, at[1], w, at[1]+h), copy, result -> {
                    if (generation != id) return;
                    pending = false;
                    if (result == PixelCopy.SUCCESS && !active() && pager.getScrollX() == page && toolbar.isShown()
                            && toolbar.hasWindowFocus() && !ChatWindowInsetsCoordinator.isTopOwned(activity.getWindow())) {
                        frame = copy;
                        hasLeft = includeLeft;
                        clip = mask;
                        next = android.os.SystemClock.uptimeMillis() + 15000;
                    }
                }, toolbar.getHandler());
            } catch (RuntimeException unavailable) { pending = false; }
        });
    }

    private static void capsule(Path mask, RectF button) {
        RectF area = new RectF(button);
        float shadow = button.height() * .19f;
        area.inset(-shadow, -shadow);
        mask.addRoundRect(area, area.height()/2, area.height()/2, Path.Direction.CW);
    }

    void extend() { expires = android.os.SystemClock.uptimeMillis() + 650; }
    boolean active() { return android.os.SystemClock.uptimeMillis() < expires; }

    boolean fits(View toolbar) {
        return frame != null && frame.getWidth() == toolbar.getWidth() && frame.getHeight() == toolbar.getHeight();
    }

    void draw(Canvas canvas) {
        int save = canvas.save();
        canvas.clipPath(clip);
        canvas.drawBitmap(frame, 0, 0, null);
        canvas.restoreToCount(save);
    }
}
