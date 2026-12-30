package dev.weliquid.feature;

import android.graphics.drawable.Drawable;
import android.view.View;

import java.lang.reflect.Method;

import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedBridge;
import dev.weliquid.xposed.XposedHelpers;
import dev.weliquid.xposed.callbacks.XC_LoadPackage;
import dev.weliquid.WexStore;

/** 聊天气泡自定义背景/毛玻璃渲染 Hook 入口。 */
public final class BubbleFeature {
    private static final int MESSAGE_SHELL = 0x7f090f51;
    public static final BubbleFeature INSTANCE = new BubbleFeature();

    private static final String KEY_BUBBLE = "bubble_blur_radius";
    private static final String KEY_ENABLED = "bubble_enabled";
    private static boolean registered;

    private BubbleFeature() {
    }

    public synchronized void init(XC_LoadPackage.LoadPackageParam lpparam) {
        if (lpparam == null) {
            return;
        }
        migrateOldSetting();
        if (!registered) {
            hookBubble(lpparam);
        }
    }

    private void hookBubble(XC_LoadPackage.LoadPackageParam lpparam) {
        try {
            Class<?> viewClass = lpparam.classLoader != null
                    ? lpparam.classLoader.loadClass("android.view.View")
                    : View.class;
            Method setBackground = XposedHelpers.findMethodExact(
                    viewClass, "setBackground", Drawable.class);
            XposedBridge.hookMethod(setBackground, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    BubbleApply.onBackground(param.thisObject);
                }
            });
            registered = true;
            // XML sets the call background before its status label has been inflated.
            XposedBridge.hookMethod(XposedHelpers.findMethodExact(viewClass, "onFinishInflate"), new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    if (param.thisObject instanceof View view && view.getId() == MESSAGE_SHELL)
                        BubbleApply.onBackground(view);
                }
            });
        } catch (Throwable t) {
            log("bubble hook fail: " + t.getMessage());
        }
    }

    private void migrateOldSetting() {
        WexStore store = WexStore.INSTANCE;
        String current = store.getString(KEY_ENABLED, "");
        if (!current.isEmpty()) {
            return;
        }
        boolean enabled;
        if (!store.getString(KEY_BUBBLE, "").isEmpty()) {
            enabled = !"0".equals(store.getString(KEY_BUBBLE, "4"));
        } else {
            enabled = store.getBool("bubble_glass_enabled", true);
        }
        store.putBool(KEY_ENABLED, enabled);
    }

    private void log(String msg) {
        XposedBridge.log("W\u0415\u0425: " + msg);
        try {
            WexStore.INSTANCE.appendLog(msg);
        } catch (Exception ignored) {
        }
    }
}
