package dev.mindlink.feature;

import android.app.Activity;

import dev.mindlink.xposed.XC_MethodHook;
import dev.mindlink.xposed.XposedBridge;

/** 顶栏生命周期与标题文案 Hook。 */
public final class TopBarHomeHook extends XC_MethodHook {

    @Override
    protected void beforeHookedMethod(MethodHookParam param) {
        TopBarFeature.onTitleText(param);
    }

    @Override
    protected void afterHookedMethod(MethodHookParam param) {
        try {
            Object target = param.thisObject;
            if (target instanceof Activity activity) {
                // Disabled must still reach apply so already-inserted views can be removed.
                TopBarFeature.INSTANCE.applyTopBar(activity);
            }
        } catch (Throwable ignored) {
            XposedBridge.log("WEX: TopBar lifecycle apply failed");
        }
    }
}
