package dev.weliquid.xposed;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;

import dev.weliquid.feature.SettingsShell;

/** 微信内模块设置面板 Dialog 宿主。 */
public final class SettingsPanelHelper {
    public static final SettingsPanelHelper INSTANCE = new SettingsPanelHelper();

    private SettingsPanelHelper() {
    }

    public void show(Activity act, Runnable onClose) {
        if (act == null) {
            return;
        }
        Dialog dialog = new Dialog(act, android.R.style.Theme_Translucent_NoTitleBar);
        boolean isDark = (act.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(SettingsShell.windowBackground(isDark)));
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            window.setDecorFitsSystemWindows(false);
            window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            window.setStatusBarColor(Color.BLACK);
            window.setNavigationBarColor(Color.BLACK);
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            window.setAttributes(lp);
            SettingsShell.applyBarAppearance(window, isDark);
            dialog.setOnDismissListener(d -> {
                if (onClose != null) {
                    onClose.run();
                }
            });
        }
        View content = SettingsShell.build(act, dialog);
        dialog.setContentView(content);
        dialog.show();
    }
}
