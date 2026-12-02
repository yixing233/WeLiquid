package dev.mindlink.feature;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.drawable.BitmapDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

import java.util.ArrayList;

import dev.mindlink.xposed.XC_MethodHook;
import dev.mindlink.xposed.XposedBridge;
import dev.mindlink.WexStore;

/**
 * 来源：DecorView 全屏 ImageView 蒙层的方案参照 WeKit 的
 * features/items/beautify/ApplyGlobalBackground.kt（GPL-3.0）。
 */
public final class TabBgDrawHook extends XC_MethodHook {
    private static final String TAG_BG = "wex_tab_bg_overlay";
    private static final ArrayList<ImageView> OVERLAYS = new ArrayList<>();

    public TabBgDrawHook() {
    }

    @Override
    protected void beforeHookedMethod(MethodHookParam param) {
    }

    static Activity activityOf(View view) {
        try {
            Context ctx = view.getContext();
            while (ctx != null) {
                if (ctx instanceof Activity activity) {
                    return activity;
                }
                if (!(ctx instanceof ContextWrapper wrapper)) {
                    break;
                }
                ctx = wrapper.getBaseContext();
            }
            Context rootCtx = view.getRootView().getContext();
            if (rootCtx instanceof Activity activity) {
                return activity;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    static void hideOverlay(View view) {
        try {
            View root = view.getRootView();
            if (root == null) {
                return;
            }
            View overlay = findOverlayDeep(root);
            if (overlay == null) {
                return;
            }
            if (overlay.getVisibility() != View.GONE) {
                overlay.setVisibility(View.GONE);
            }
        } catch (Throwable ignored) {
        }
    }

    static View findOverlayDeep(View view) {
        if (view == null) {
            return null;
        }
        try {
            if (TAG_BG.equals(view.getTag())) {
                return view;
            }
            if (!(view instanceof ViewGroup group)) {
                return null;
            }
            int count = group.getChildCount();
            for (int i = 0; i < count; i++) {
                View found = findOverlayDeep(group.getChildAt(i));
                if (found != null) {
                    return found;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    static boolean isInChattingTree(View view) {
        try {
            View current = view;
            while (current != null) {
                String name = current.getClass().getName();
                if (name.startsWith("com.tencent.mm.ui.chatting.ChattingUI")
                        || name.equals("com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout")
                        || name.equals("com.tencent.mm.ui.chatting.view.MMChattingListView")) {
                    return true;
                }
                if (!(current.getParent() instanceof View parent)) {
                    return false;
                }
                current = parent;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    static boolean isHomeActivity(Activity activity) {
        if (activity == null) {
            return false;
        }
        try {
            return "com.tencent.mm.ui.LauncherUI".equals(activity.getClass().getName());
        } catch (Throwable ignored) {
            return false;
        }
    }

    static boolean isExcludedPage(Context context) {
        if (context == null) {
            return false;
        }
        Context ctx = context;
        while (ctx instanceof ContextWrapper) {
            if (ctx instanceof Activity) {
                String name = ctx.getClass().getName();
                return name.startsWith("com.tencent.mm.plugin.scanner.")
                        || name.startsWith("com.tencent.mm.plugin.recordvideo.")
                        || name.startsWith("com.tencent.mm.ui.chatting.gallery.")
                        || name.startsWith("com.tencent.mm.ui.chatting.");
            }
            ctx = ((ContextWrapper) ctx).getBaseContext();
        }
        return false;
    }

    static int readAlpha() {
        int alpha = 70;
        try {
            String raw = WexStore.INSTANCE.getString("tab_bg_alpha_0", "70");
            if (raw != null && !raw.isEmpty()) {
                alpha = Integer.parseInt(raw);
            }
        } catch (Throwable ignored) {
        }
        if (alpha < 0) {
            alpha = 0;
        }
        if (alpha > 255) {
            alpha = 255;
        }
        return alpha;
    }

    static void trackOverlay(ImageView imageView) {
        try {
            if (OVERLAYS.size() > 16) {
                OVERLAYS.clear();
            }
            OVERLAYS.add(imageView);
        } catch (Throwable ignored) {
        }
    }

    public static void refreshOverlays() {
        HomeWallpaperFeature.refresh();
    }
}
