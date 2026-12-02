package dev.mindlink.feature;

import android.app.Activity;
import android.widget.ListView;

import dev.mindlink.xposed.callbacks.XC_LoadPackage;

/** 会话筛选兼容转发入口，实际逻辑由 ConversationGroupingFeature 实现。 */
public final class ConversationFilterFeature {
    public static final ConversationFilterFeature INSTANCE = new ConversationFilterFeature();

    private ConversationFilterFeature() {
    }

    public void init(XC_LoadPackage.LoadPackageParam lpparam) {
        ConversationGroupingFeature.INSTANCE.init(lpparam);
    }

    public static void onHomeReady(Activity activity) {
        ConversationGroupingFeature.INSTANCE.onHomeReady(activity);
    }

    public static void releaseList(ListView listView) {
        ConversationGroupingFeature.INSTANCE.releaseList(listView);
    }
}
