package dev.mindlink.feature;

import android.app.Activity;

/** 调起 {@link ImagePicker#pick} 的直接桥接（单 APK 内不再需要动态代理）。 */
public final class PickCallback {

    private final Activity activity;
    private String lastKey;

    public PickCallback(Activity activity) {
        this.activity = activity;
    }

    /** 打开选图，选中后写回 key 并刷新对应特性。 */
    public void pick(String key) {
        try {
            lastKey = key;
            ImagePicker.INSTANCE.pick(activity, key, path -> {
                String saved = path == null ? "" : String.valueOf(path);
                try {
                    dev.mindlink.xposed.XposedBridge.log("WEX: 选图结果 -> " + saved);
                } catch (Throwable ignore) {
                }
                refreshAfterPick();
                return null;
            });
        } catch (Throwable t) {
            toast("打开选图失败: " + t);
        }
    }

    private void refreshAfterPick() {
        try {
            if (GlobalWallpaper.KEY_PATH.equals(lastKey)
                    || (lastKey != null && lastKey.startsWith("tab_bg_"))) {
                HomeWallpaperFeature.refresh();
            } else if (GlobalBackgroundFeature.KEY_PATH.equals(lastKey)) {
                GlobalBackgroundFeature.refresh();
            } else if (lastKey != null && lastKey.startsWith("bubble_bg_")) {
                BubbleApply.refresh();
            }
        } catch (Throwable ignore) {
        }
    }

    private void toast(String msg) {
        try {
            ImagePicker.INSTANCE.toast(activity, msg);
        } catch (Throwable ignore) {
        }
    }
}
