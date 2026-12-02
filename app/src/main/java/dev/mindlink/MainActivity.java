package dev.mindlink;

import android.app.Activity;
import android.os.Bundle;
import android.view.Window;

import dev.mindlink.feature.AboutPageBuilder;

/** 模块桌面入口 Activity，托管 Compose 关于/诊断/日志与重启桥接页面。 */
public final class MainActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Window window = getWindow();
        if (window != null) {
            window.setDecorFitsSystemWindows(false);
            window.setStatusBarColor(0);
            window.setNavigationBarColor(0);
            window.setNavigationBarContrastEnforced(false);
        }
        setContentView(AboutPageBuilder.build(this, savedInstanceState));
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        AboutPageBuilder.save(this, outState);
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onResume() {
        super.onResume();
        AboutPageBuilder.lifecycle(this, true);
    }

    @Override
    protected void onPause() {
        AboutPageBuilder.lifecycle(this, false);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        AboutPageBuilder.dispose(this);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (AboutPageBuilder.back(this)) {
            return;
        }
        super.onBackPressed();
    }
}
