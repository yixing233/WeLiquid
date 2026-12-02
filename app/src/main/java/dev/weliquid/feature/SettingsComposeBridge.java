package dev.weliquid.feature;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.view.View;

import java.util.Map;
import java.util.function.Function;

import dev.weliquid.compose.SettingsUi;

/**
 * Direct bridge to the unified Material3 settings panel. Module resources are still resolved via
 * createPackageContext("dev.weliquid") when running inside the WeChat host process.
 */
public final class SettingsComposeBridge {
    private static final String TAG = "WeLiquidSettingsView";

    private SettingsComposeBridge() { }

    public static View build(Activity activity, Bundle saved, Bundle values,
                             Map<String, Function<String, String>> writers,
                             Map<String, Runnable> actions,
                             Map<String, Function<String, String>> readers,
                             boolean dark) {
        Context module = moduleContext(activity);
        View view = SettingsUi.create(activity, module, saved, values, writers, actions, readers, dark);
        view.setTag(TAG);
        return view;
    }

    public static void save(View view, Bundle output) {
        if (requireTagged(view)) SettingsUi.save(view, output);
    }

    public static void dispose(View view) {
        if (requireTagged(view)) SettingsUi.dispose(view);
    }

    /** Returns true when the panel consumed back by leaving a detail page. */
    public static boolean back(View view) {
        return requireTagged(view) && SettingsUi.back(view);
    }

    private static boolean requireTagged(View view) {
        if (view == null) return false;
        if (!TAG.equals(view.getTag())) throw new IllegalArgumentException("Not a WeLiquid settings view");
        return true;
    }

    private static Context moduleContext(Activity activity) {
        if ("dev.weliquid".equals(activity.getPackageName())) return activity;
        try {
            return activity.createPackageContext("dev.weliquid", Context.CONTEXT_IGNORE_SECURITY);
        } catch (android.content.pm.PackageManager.NameNotFoundException error) {
            throw new IllegalStateException("Installed WeLiquid resources are unavailable", error);
        }
    }
}
