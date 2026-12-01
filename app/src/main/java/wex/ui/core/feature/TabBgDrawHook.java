package wex.ui.core.feature;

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
import wex.ui.core.WexStore;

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
        try {
            if (!(param.thisObject instanceof View view)) {
                return;
            }
            // 只在聊天页视图树内跳过壁纸蒙层；其余页面一律保持原生行为。
            // （聊天页叠在主界面之上，Activity 仍是 LauncherUI，只能靠视图树判断）
            boolean inChatting = isInChattingTree(view);
            XposedBridge.log("WEX: 壁纸判断 inChatting=" + inChatting + " cls=" + view.getClass().getName());
            if (inChatting) {
                hideOverlay(view);
                return;
            }
            if (!WexStore.INSTANCE.getBool("tab_bg_enabled", false)) {
                return;
            }
            if (view.getWidth() <= 0 || view.getHeight() <= 0) {
                return;
            }
            // 优先用「全局壁纸」；没有配置时再回落到原来的四页分页图
            BitmapDrawable drawable = GlobalWallpaper.getDrawable(view);
            if (drawable == null) {
                int idx = TabBackgroundFeature.INSTANCE.pageIndexOf(view);
                if (idx < 0 || idx >= 4) {
                    return;
                }
                drawable = TabBackgroundFeature.INSTANCE.bgDrawable(idx, view);
            }
            if (drawable == null) {
                return;
            }
            View rootView = view.getRootView();
            if (!(rootView instanceof ViewGroup root)) {
                return;
            }
            View existing = root.findViewWithTag(TAG_BG);
            ImageView overlay = existing instanceof ImageView ? (ImageView) existing : null;
            if (overlay == null) {
                overlay = new ImageView(view.getContext());
                overlay.setTag(TAG_BG);
                overlay.setClickable(false);
                overlay.setFocusable(false);
                overlay.setScaleType(ImageView.ScaleType.CENTER_CROP);
                overlay.setLayoutParams(new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
                overlay.setElevation(100.0f);
                root.addView(overlay);
            }
            // 只在「新建那一刻」做一次设置，避免每帧触发重布局导致顶部筛选栏闪烁。
            if (overlay.getDrawable() == null) {
                overlay.setImageDrawable(drawable);
                overlay.setAlpha(readAlpha() / 255.0f);
                trackOverlay(overlay);
                overlay.bringToFront();
            }
            if (overlay.getVisibility() != View.VISIBLE) {
                overlay.setVisibility(View.VISIBLE);
            }
        } catch (Throwable ignored) {
        }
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
        try {
            float alpha = readAlpha() / 255.0f;
            for (int i = 0; i < OVERLAYS.size(); i++) {
                ImageView overlay = OVERLAYS.get(i);
                if (overlay != null) {
                    overlay.setAlpha(alpha);
                    overlay.invalidate();
                }
            }
            OVERLAYS.clear();
        } catch (Throwable ignored) {
        }
    }
}
