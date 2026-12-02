package dev.mindlink.feature;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import android.view.View;

import dev.mindlink.compose.DesktopUi;

/** Direct bridge to the unified Material3 DesktopUi inside the single APK. */
final class ComposePayloadBridge {
    private static final String TAG = "mdl_isolated_compose";

    private ComposePayloadBridge() { }

    static View build(Activity activity, Bundle saved) {
        ensureModuleProcess(activity);
        View view = DesktopUi.create(activity, saved);
        view.setTag(TAG);
        return view;
    }

    static void save(Activity activity, Bundle state) {
        View view = tagged(activity);
        if (view != null) DesktopUi.save(view, state);
    }

    static void lifecycle(Activity activity, boolean resumed) {
        View view = tagged(activity);
        if (view != null) DesktopUi.lifecycle(view, resumed);
    }

    static void dispose(Activity activity) {
        View view = tagged(activity);
        if (view != null) DesktopUi.dispose(view);
    }

    static boolean back(Activity activity) {
        View view = tagged(activity);
        return view != null && DesktopUi.back(view);
    }

    private static View tagged(Activity activity) {
        ensureModuleProcess(activity);
        return activity.getWindow().getDecorView().findViewWithTag(TAG);
    }

    private static void ensureModuleProcess(Activity activity) {
        if (!"dev.mindlink".equals(activity.getPackageName()) || !"dev.mindlink".equals(Application.getProcessName())) {
            throw new IllegalStateException("Compose UI is desktop-process only");
        }
    }
}
