package dev.weliquid.feature;

import android.graphics.Canvas;
import android.graphics.RectF;
import android.view.View;

/** Wallpaper optics when available; a legible, inexpensive material on a plain post. */
final class MomentsCommentGlass {
    private final View owner;
    private final boolean dark;
    private final boolean forceLiquid;
    private final float dp;
    private final MomentsCommentMaterial plain = new MomentsCommentMaterial();
    private WallpaperGlass wallpaper;
    private boolean unavailable;

    MomentsCommentGlass(View owner, float dp, boolean dark) {
        this(owner, dp, dark, true);
    }

    static MomentsCommentGlass forButton(View owner, boolean dark) {
        // Let the moments_cards material selection apply to the action button.
        return new MomentsCommentGlass(owner, owner.getResources().getDisplayMetrics().density, dark, false);
    }

    private MomentsCommentGlass(View owner, float dp, boolean dark, boolean forceLiquid) {
        this.owner = owner; this.dp = dp; this.dark = dark;
        this.forceLiquid = forceLiquid;
    }

    boolean draw(Canvas canvas, RectF rect) {
        if (rect.isEmpty()) return false;
        // Uniform post backgrounds provide nothing to refract, but still cost GPU work.
        if (!unavailable && canvas.isHardwareAccelerated() && WallpaperUnderlay.find(owner) != null) {
            try {
                if (wallpaper == null) {
                    wallpaper = new WallpaperGlass(owner, "moments_cards", 12 * dp, dark);
                    if (forceLiquid) wallpaper.liquid();
                }
                if (wallpaper.paint(canvas, rect, null)) return true;
            } catch (RuntimeException | LinkageError error) {
                unavailable = true;
                release();
                NavigationBarFeature.log("朋友圈评论玻璃回退 " + error.getClass().getSimpleName());
            }
        } else if (wallpaper != null) {
            wallpaper.release();
            wallpaper = null;
        }
        plain.draw(canvas, rect, dp, dark);
        return true;
    }

    void release() {
        if (wallpaper != null) wallpaper.release();
        wallpaper = null;
    }
}
