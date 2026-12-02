package dev.weliquid.feature;

import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.widget.ImageView;

public class LucideIcons {
    public static Drawable drawable(String name, int size, int color) {
        if (!name.equals("wex_setting_icon.png") && !name.equals("mark_read.png")) throw new AssertionError(name);
        if (size <= 0) throw new AssertionError("icon size");
        return new ColorDrawable(color);
    }

    public static Drawable drawable(String name, int size, int color, float padding) {
        if (padding < 1f) throw new AssertionError("padding");
        return drawable(name, size, color);
    }

    /** JVM double: no pixels to measure, so callers keep the native-box fallback. */
    public static int[] matchNative(ImageView nativeIcon, String name, int boxWidth, int boxHeight) {
        return null;
    }

    public static int[] matchNative(ImageView nativeIcon, String name, int boxWidth, int boxHeight, float padding) {
        if (padding < 1f) throw new AssertionError("padding");
        return null;
    }
}
