package dev.mindlink.feature;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;

import java.io.File;
import java.util.HashMap;

import dev.mindlink.xposed.callbacks.XC_LoadPackage;
import dev.mindlink.WexStore;

/** 首页四页背景入口（已委托至 {@link HomeWallpaperFeature}）。 */
public final class TabBackgroundFeature {
    public static final TabBackgroundFeature INSTANCE = new TabBackgroundFeature();

    private static final String[] KEYS = { "tab_bg_0", "tab_bg_1", "tab_bg_2", "tab_bg_3" };
    private static final HashMap<String, Bitmap> bmpCache = new HashMap<>();
    private static final HashMap<String, BitmapDrawable> drawableCache = new HashMap<>();

    private TabBackgroundFeature() {
    }

    public void init(XC_LoadPackage.LoadPackageParam lpparam) {
        HomeWallpaperFeature.init();
    }

    BitmapDrawable bgDrawable(int idx, View view) {
        try {
            if (idx < 0 || idx >= KEYS.length || view == null) {
                return null;
            }
            String key = KEYS[idx];
            BitmapDrawable cachedDrawable = drawableCache.get(key);
            if (cachedDrawable != null) {
                return cachedDrawable;
            }
            String path = WexStore.INSTANCE.getString(key, "");
            if (path.isEmpty() || !new File(path).exists()) {
                return null;
            }
            Bitmap bmp = bmpCache.get(key);
            if (bmp == null || bmp.isRecycled()) {
                bmp = BitmapFactory.decodeFile(path);
                if (bmp != null) {
                    bmpCache.put(key, bmp);
                }
            }
            if (bmp == null) {
                return null;
            }
            BitmapDrawable drawable = new BitmapDrawable(view.getResources(), bmp);
            drawableCache.put(key, drawable);
            return drawable;
        } catch (Throwable ignored) {
            return null;
        }
    }

    int pageIndexOf(View container) {
        try {
            if (container == null) {
                return -1;
            }
            ViewParent parent = container.getParent();
            return (parent instanceof ViewGroup) ? ((ViewGroup) parent).indexOfChild(container) : -1;
        } catch (Throwable ignored) {
            return -1;
        }
    }
}
