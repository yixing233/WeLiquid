package dev.weliquid.feature;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.view.View;
import android.widget.ImageView;

import java.util.Iterator;
import java.util.LinkedHashMap;

import dev.weliquid.WexStore;

/**
 * 首页与全局背景共用的壁纸图片缓存。
 *
 * 来源：DecorView 全屏 ImageView 蒙层的方案参照 WeKit 的
 * `features/items/beautify/ApplyGlobalBackground.kt`（GPL-3.0）。
 *
 * 这里提供单一全局壁纸（key = tab_bg_global），四页共用一张，换图只改这一处。
 */
public final class GlobalWallpaper {

    public static final String KEY_PATH = "tab_bg_global";
    private static final String KEY_ALPHA = "tab_bg_alpha_0";
    private static final int DEFAULT_ALPHA = 255;
    private static final int MAX_CACHED_BITMAPS = 2;
    private static final long MAX_IMAGE_PIXELS = 12_600_000L;
    private static final int TAG_BITMAP_KEY = 0x7E000222;

    private static final LinkedHashMap<String, CachedBitmap> BITMAPS =
            new LinkedHashMap<String, CachedBitmap>(8, 0.75f, true);
    private static final java.util.WeakHashMap<View, SampleImage> SAMPLES =
            new java.util.WeakHashMap<View, SampleImage>();

    private static final class CachedBitmap {
        final Bitmap bitmap;
        final long modified, length;

        CachedBitmap(Bitmap bitmap, long modified, long length) {
            this.bitmap = bitmap; this.modified = modified; this.length = length;
        }
    }

    private static final class SampleImage {
        final Bitmap source;
        final int width, height;
        final BitmapDrawable drawable;

        SampleImage(Bitmap source, int width, int height, BitmapDrawable drawable) {
            this.source = source; this.width = width; this.height = height; this.drawable = drawable;
        }
    }

    private GlobalWallpaper() {
    }

    /** 有全局壁纸时返回它的 drawable，否则返回 null（调用方回落到原分页逻辑）。 */
    public static synchronized BitmapDrawable getDrawable(View anyView) {
        String path = currentPath();
        if (path.length() == 0) {
            return null;
        }
        Bitmap bitmap = bitmapFor(path);
        if (bitmap == null) {
            return null;
        }
        return new BitmapDrawable(anyView.getResources(), bitmap);
    }

    /** 按路径加载位图，加载失败时清空。 */
    public static synchronized void loadInto(ImageView view, String path) {
        applyTo(view, path);
    }

    /** 仅当文件或解码位图变化时更新 ImageView，避免每帧重复 setImageDrawable。 */
    static synchronized boolean applyTo(ImageView view, String path) {
        if (view == null) return false;
        Bitmap bitmap = bitmapFor(path);
        if (bitmap == null || bitmap.isRecycled()) {
            view.setImageDrawable(null);
            view.setTag(TAG_BITMAP_KEY, null);
            return false;
        }
        if (view.getDrawable() == null || view.getTag(TAG_BITMAP_KEY) != bitmap) {
            view.setImageDrawable(new BitmapDrawable(view.getResources(), bitmap));
            view.setTag(TAG_BITMAP_KEY, bitmap);
        }
        return true;
    }

    /** Stable identity per root/file revision, with the same CENTER_CROP geometry as the overlay. */
    static synchronized BitmapDrawable drawableFor(View view, String path) {
        Bitmap bitmap = bitmapFor(path);
        int width = view.getWidth(), height = view.getHeight();
        if (bitmap == null || width <= 0 || height <= 0) return null;
        SampleImage cached = SAMPLES.get(view);
        if (cached != null && cached.source == bitmap && cached.width == width && cached.height == height) {
            return cached.drawable;
        }
        float sample = Math.max(1f, Math.max(width, height) / 1024f);
        int w = Math.max(1, Math.round(width / sample)), h = Math.max(1, Math.round(height / sample));
        Bitmap cropped = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        float scale = Math.max((float) w / bitmap.getWidth(), (float) h / bitmap.getHeight());
        float bw = bitmap.getWidth() * scale, bh = bitmap.getHeight() * scale;
        android.graphics.Canvas canvas = new android.graphics.Canvas(cropped);
        canvas.drawBitmap(bitmap, null, new android.graphics.RectF((w - bw) / 2, (h - bh) / 2,
                (w + bw) / 2, (h + bh) / 2), new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG));
        BitmapDrawable drawable = new BitmapDrawable(view.getResources(), cropped);
        drawable.setGravity(android.view.Gravity.FILL);
        drawable.setBounds(0, 0, width, height);
        SAMPLES.put(view, new SampleImage(bitmap, width, height, drawable));
        return drawable;
    }

    static String currentPath() {
        try {
            String path = WexStore.INSTANCE.getString(KEY_PATH, "");
            return path == null ? "" : path.trim();
        } catch (Throwable ignored) {
            return "";
        }
    }

    /** 首页全局壁纸优先，未配置时回落到旧的四页分页壁纸键。 */
    static String homePath() {
        String path = currentPath();
        if (path.length() > 0) return path;
        for (int i = 0; i < 4; i++) {
            try {
                String legacy = WexStore.INSTANCE.getString("tab_bg_" + i, "");
                if (legacy != null && legacy.trim().length() > 0) return legacy.trim();
            } catch (Throwable ignored) { }
        }
        return "";
    }

    private static synchronized Bitmap bitmapFor(String path) {
        if (path == null) return null;
        String clean = path.trim();
        if (clean.startsWith("file://")) clean = clean.substring(7);
        if (clean.length() == 0) return null;
        java.io.File file = new java.io.File(clean);
        if (!file.exists()) {
            BITMAPS.remove(clean);
            return null;
        }
        long modified = file.lastModified(), length = file.length();
        CachedBitmap cached = BITMAPS.get(clean);
        if (cached != null && cached.bitmap != null && !cached.bitmap.isRecycled()
                && cached.modified == modified && cached.length == length) {
            return cached.bitmap;
        }
        Bitmap decoded;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(clean, bounds);
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = 1;
            // Keep portrait wallpapers at native resolution, including 1440p and 4K.
            while ((long) (bounds.outWidth / options.inSampleSize) * (bounds.outHeight / options.inSampleSize)
                    > MAX_IMAGE_PIXELS || Math.max(bounds.outWidth, bounds.outHeight) / options.inSampleSize > 8192) {
                options.inSampleSize *= 2;
            }
            decoded = BitmapFactory.decodeFile(clean, options);
        } catch (Throwable ignored) {
            decoded = null;
        }
        if (decoded == null) {
            BITMAPS.remove(clean);
            return null;
        }
        BITMAPS.put(clean, new CachedBitmap(decoded, modified, length));
        while (BITMAPS.size() > MAX_CACHED_BITMAPS) {
            Iterator<String> it = BITMAPS.keySet().iterator();
            if (!it.hasNext()) break;
            it.next();
            it.remove();
        }
        SAMPLES.clear();
        return decoded;
    }

    /** 当前不透明度 0~255。 */
    public static int readAlpha() {
        try {
            String raw = WexStore.INSTANCE.getString(KEY_ALPHA, String.valueOf(DEFAULT_ALPHA));
            if (raw == null || raw.length() == 0) {
                return DEFAULT_ALPHA;
            }
            int v = Integer.parseInt(raw.trim());
            return Math.max(0, Math.min(255, v));
        } catch (Throwable t) {
            return DEFAULT_ALPHA;
        }
    }

    public static void writeAlpha(int alpha) {
        int v = Math.max(0, Math.min(255, alpha));
        try {
            for (int i = 0; i < 4; i++) {
                WexStore.INSTANCE.putString("tab_bg_alpha_" + i, String.valueOf(v));
            }
        } catch (Throwable ignore) {
        }
    }
}
