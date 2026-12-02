package dev.weliquid.feature;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;

/**
 * Platform-only entry used by the existing smali desktop activities.
 *
 * Desktop and host UI share the packaged Material3 runtime, with separate lifecycle owners.
 */
public final class AboutPageBuilder {
    private AboutPageBuilder() { }
    public static View build(Activity activity) { return build(activity, null); }
    public static View build(Activity activity, Bundle saved) {
        View restart = WechatRestartBridge.tryBuild(activity, saved);
        if (restart != null) return restart;
        return ComposePayloadBridge.build(activity, saved);
    }
    public static void save(Activity activity, Bundle state) { ComposePayloadBridge.save(activity, state); }
    public static boolean back(Activity activity) {
        return WechatRestartBridge.back(activity) || ComposePayloadBridge.back(activity);
    }
    public static void lifecycle(Activity activity, boolean resumed) {
        if (WechatRestartBridge.lifecycle(activity, resumed)) return;
        ComposePayloadBridge.lifecycle(activity, resumed);
    }
    public static void dispose(Activity activity) {
        if (WechatRestartBridge.dispose(activity)) return;
        ComposePayloadBridge.dispose(activity);
    }
}
