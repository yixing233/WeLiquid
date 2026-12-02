package dev.mindlink.feature;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewParent;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.RelativeLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;

import dev.mindlink.xposed.XC_MethodHook;
import dev.mindlink.xposed.XposedBridge;
import dev.mindlink.xposed.XposedHelpers;
import dev.mindlink.xposed.callbacks.XC_LoadPackage;
import dev.mindlink.WexStore;
import dev.mindlink.core.ViewFinder;

/** 首页顶栏标题、头像昵称资料区与搜索胶囊。 */
public final class TopBarFeature {
    public static final TopBarFeature INSTANCE = new TopBarFeature();

    // HomeTopBarCards 与 ProfileView 精确匹配该含西里尔字母的 Tag，不可改为 ASCII。
    static final String TAG_PROFILE = "w\u0435\u0445_top_profile";
    static final String TAG_SEARCH = "w\u0435\u0445_top_search";
    private static final String TAG_SEARCH_HINT = "wex_top_search_hint";
    private static final String FIELD_ORIGINAL_TITLE = "wex.top.originalTitle";

    private static Bitmap cachedIcon;
    private static WeakReference<View> searchBtn;
    private static WeakReference<View> searchHeader;
    private static WeakReference<ListView> searchList;
    private static int searchVisibility;
    private static boolean resumeHookRegistered;
    private static boolean titleHookRegistered;
    private static boolean updatingTitle;

    private TopBarFeature() {
    }

    public synchronized void init(XC_LoadPackage.LoadPackageParam lpparam) {
        init(lpparam, null);
    }

    public synchronized void init(XC_LoadPackage.LoadPackageParam lpparam, String modPath) {
        if (!resumeHookRegistered) {
            try {
                XposedHelpers.findAndHookMethod(Activity.class, "onResume", new TopBarHomeHook());
                resumeHookRegistered = true;
            } catch (Throwable e) {
                log("顶栏改造 Hook 失败: " + e.getMessage());
            }
        }
        if (!titleHookRegistered) {
            try {
                XposedHelpers.findAndHookMethod(
                        TextView.class,
                        "setText",
                        CharSequence.class,
                        TextView.BufferType.class,
                        boolean.class,
                        int.class,
                        new TopBarHomeHook());
                titleHookRegistered = true;
            } catch (Throwable e) {
                log("顶栏标题 setText Hook 失败: " + e.getMessage());
            }
        }
    }

    public static boolean isHomeActivity(Activity act) {
        return act != null && !act.isFinishing() && !act.isDestroyed()
                && "com.tencent.mm.ui.LauncherUI".equals(act.getClass().getName());
    }

    public void applyTopBar(Activity act) {
        if (!isHomeActivity(act) || act.getWindow() == null) {
            return;
        }
        View rawDecor = act.getWindow().getDecorView();
        if (!(rawDecor instanceof ViewGroup decor)) {
            return;
        }
        decor.post(() -> applyTopBarOnUi(decor, act));
    }

    private void applyTopBarOnUi(ViewGroup decor, Activity act) {
        if (!isHomeActivity(act) || !decor.isAttachedToWindow()) {
            return;
        }
        boolean enabled;
        try {
            enabled = WexStore.INSTANCE.getBool("top_profile_enabled", false);
        } catch (Throwable ignored) {
            XposedBridge.log("WEX: TopBar configuration unavailable");
            return;
        }

        try {
            updateTitle(decor, enabled);
        } catch (Throwable ignored) {
            XposedBridge.log("WEX: TopBar title refresh failed");
        }

        try {
            if (enabled) {
                insertProfile(act, decor);
            } else {
                removeOwnedView(decor.findViewWithTag(TAG_PROFILE));
            }
        } catch (Throwable ignored) {
            XposedBridge.log("WEX: TopBar profile refresh failed");
        }

        try {
            updateSearch(decor, act, enabled);
        } catch (Throwable ignored) {
            XposedBridge.log("WEX: TopBar search refresh failed");
        }
    }

    public static void onTitleText(XC_MethodHook.MethodHookParam param) {
        try {
            if (updatingTitle || param == null || !(param.thisObject instanceof TextView tv)) {
                return;
            }
            if (!isHomeTitle(tv) || param.args == null || param.args.length == 0
                    || !(param.args[0] instanceof CharSequence seq)) {
                return;
            }
            Object existing = XposedHelpers.getAdditionalInstanceField(tv, FIELD_ORIGINAL_TITLE);
            if (existing == null && !"微信".equals(seq.toString())) {
                return;
            }
            XposedHelpers.setAdditionalInstanceField(tv, FIELD_ORIGINAL_TITLE, seq);
            if (WexStore.INSTANCE.getBool("top_profile_enabled", false)) {
                String custom = WexStore.INSTANCE.getString("top_title", "");
                if (!custom.isEmpty()) {
                    param.args[0] = custom;
                }
            }
        } catch (Throwable ignored) {
            XposedBridge.log("WEX: TopBar title hook skipped");
        }
    }

    private static boolean isHomeTitle(TextView tv) {
        Context ctx = tv.getContext();
        Activity act = null;
        while (ctx != null) {
            if (ctx instanceof Activity) {
                act = (Activity) ctx;
                break;
            }
            if (!(ctx instanceof ContextWrapper wrapper)) {
                break;
            }
            Context next = wrapper.getBaseContext();
            if (next == ctx) {
                break;
            }
            ctx = next;
        }
        if (!isHomeActivity(act)) {
            return false;
        }
        for (ViewParent parent = tv.getParent(); parent instanceof View cur; parent = cur.getParent()) {
            if (TAG_PROFILE.equals(cur.getTag())) {
                return false;
            }
            if (cur.getClass().getName().contains("Toolbar")) {
                return true;
            }
        }
        return false;
    }

    private void updateTitle(ViewGroup decor, boolean enabled) {
        View toolbar = ViewFinder.INSTANCE.findViewByClassName(decor, "Toolbar");
        if (toolbar != null) {
            updateTitleTree(toolbar, enabled);
        }
    }

    private void updateTitleTree(View view, boolean enabled) {
        if (view == null || TAG_PROFILE.equals(view.getTag())) {
            return;
        }
        if (view instanceof TextView tv && isHomeTitle(tv)) {
            Object origObj = XposedHelpers.getAdditionalInstanceField(tv, FIELD_ORIGINAL_TITLE);
            CharSequence orig = origObj instanceof CharSequence ? (CharSequence) origObj : null;
            if (orig == null && enabled) {
                CharSequence cur = tv.getText();
                if (cur != null && "微信".equals(cur.toString())) {
                    orig = cur;
                    XposedHelpers.setAdditionalInstanceField(tv, FIELD_ORIGINAL_TITLE, orig);
                }
            }
            if (orig != null) {
                String custom = enabled ? WexStore.INSTANCE.getString("top_title", "") : "";
                CharSequence target = !custom.isEmpty() ? custom : orig;
                if (!String.valueOf(tv.getText()).equals(String.valueOf(target))) {
                    updatingTitle = true;
                    try {
                        tv.setText(target);
                    } finally {
                        updatingTitle = false;
                    }
                }
            }
            return;
        }
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                updateTitleTree(group.getChildAt(i), enabled);
            }
        }
    }

    private void insertProfile(Activity act, ViewGroup decor) {
        View toolbarView = ViewFinder.INSTANCE.findViewByClassName(decor, "Toolbar");
        if (!(toolbarView instanceof ViewGroup toolbar)) {
            log("顶栏：未找到 Toolbar");
            return;
        }
        View existing = toolbar.findViewWithTag(TAG_PROFILE);
        View profile = ProfileView.buildBar(act);
        if (profile == null) {
            removeOwnedView(existing);
            return;
        }
        if (existing != null && existing.getParent() instanceof ViewGroup parent) {
            int idx = parent.indexOfChild(existing);
            ViewGroup.LayoutParams lp = existing.getLayoutParams();
            parent.removeView(existing);
            if (idx >= 0) {
                if (lp != null) {
                    parent.addView(profile, idx, lp);
                } else {
                    parent.addView(profile, idx);
                }
            } else {
                parent.addView(profile);
            }
            return;
        }

        ViewGroup target = toolbar;
        for (int i = 0; i < toolbar.getChildCount(); i++) {
            View child = toolbar.getChildAt(i);
            if (child instanceof RelativeLayout rl) {
                target = rl;
                break;
            }
        }
        if (target instanceof RelativeLayout) {
            RelativeLayout.LayoutParams lp = new RelativeLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
            lp.addRule(RelativeLayout.ALIGN_PARENT_LEFT);
            lp.addRule(RelativeLayout.CENTER_VERTICAL);
            target.addView(profile, lp);
        } else {
            target.addView(profile, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        log("顶栏：头像昵称已插入");
    }

    private void updateSearch(ViewGroup decor, Activity act, boolean profileEnabled) {
        View header = searchHeader != null ? searchHeader.get() : null;
        ListView oldList = searchList != null ? searchList.get() : null;
        boolean searchOn = profileEnabled && WexStore.INSTANCE.getBool("top_search_bar", false);
        if (!searchOn) {
            clearSearch(header, oldList);
            return;
        }

        View foundLv = ViewFinder.INSTANCE.findListView(decor);
        if (!(foundLv instanceof ListView newList)) {
            XposedBridge.log("WEX: TopBar: home ListView unavailable; native search retained");
            clearSearch(header, oldList);
            return;
        }
        if (oldList != newList) {
            if (oldList != null && header != null) {
                try {
                    oldList.removeHeaderView(header);
                } catch (Throwable ignored) {
                }
            }
            restoreSearchButton();
            header = null;
        }
        if (header == null) {
            header = decor.findViewWithTag(TAG_SEARCH);
        }
        View nativeBtn = ViewFinder.INSTANCE.findViewByDesc(decor, "搜索", null);
        if (nativeBtn == null) {
            XposedBridge.log("WEX: TopBar: native search button unavailable");
            clearSearch(header, newList);
            return;
        }
        if (header == null) {
            header = buildSearchBar(act);
            newList.addHeaderView(header, null, false);
        }
        searchHeader = new WeakReference<>(header);
        searchList = new WeakReference<>(newList);

        View hintView = header.findViewWithTag(TAG_SEARCH_HINT);
        if (hintView instanceof TextView hintTv) {
            String customHint = WexStore.INSTANCE.getString("top_search_hint", "");
            String expected = customHint.isEmpty() ? "搜索" : customHint;
            if (!expected.contentEquals(hintTv.getText())) {
                hintTv.setText(expected);
            }
        }

        View prevBtn = searchBtn != null ? searchBtn.get() : null;
        if (prevBtn != nativeBtn) {
            restoreSearchButton();
            searchVisibility = nativeBtn.getVisibility();
            searchBtn = new WeakReference<>(nativeBtn);
        }
        if (nativeBtn.getVisibility() != View.GONE) {
            nativeBtn.setVisibility(View.GONE);
        }
    }

    private void clearSearch(View header, ListView list) {
        restoreSearchButton();
        if (header != null && list != null) {
            try {
                list.removeHeaderView(header);
            } catch (Throwable ignored) {
            }
        }
        searchHeader = null;
        searchList = null;
    }

    private static void restoreSearchButton() {
        View btn = searchBtn != null ? searchBtn.get() : null;
        if (btn != null && btn.getVisibility() != searchVisibility) {
            btn.setVisibility(searchVisibility);
        }
        searchBtn = null;
    }

    private static void removeOwnedView(View view) {
        if (view != null && view.getParent() instanceof ViewGroup parent) {
            parent.removeView(view);
        }
    }

    private View buildSearchBar(Activity act) {
        final float density = act.getResources().getDisplayMetrics().density;
        LinearLayout outer = new LinearLayout(act);
        outer.setOrientation(LinearLayout.HORIZONTAL);
        outer.setGravity(Gravity.CENTER_VERTICAL);
        outer.setTag(TAG_SEARCH);
        outer.setPadding(dp(density, 16f), dp(density, 8f), dp(density, 16f), dp(density, 8f));

        LinearLayout capsule = new LinearLayout(act);
        capsule.setOrientation(LinearLayout.HORIZONTAL);
        capsule.setGravity(Gravity.CENTER);
        capsule.setPadding(dp(density, 14f), dp(density, 9f), dp(density, 14f), dp(density, 9f));
        capsule.setClipToOutline(true);
        capsule.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), view.getHeight() / 2.0f);
            }
        });
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#F2F2F2"));
        bg.setCornerRadius((float) dp(density, 20f));
        capsule.setBackground(bg);
        capsule.setClickable(true);
        capsule.setOnClickListener(v -> {
            try {
                View btn = searchBtn != null ? searchBtn.get() : null;
                if (btn != null) {
                    btn.performClick();
                }
            } catch (Exception e) {
                log("调起原生搜索失败: " + e.getMessage());
            }
        });

        Bitmap icon = loadSearchIcon();
        if (icon != null) {
            ImageView iv = new ImageView(act);
            iv.setImageBitmap(icon);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int size = dp(density, 18f);
            capsule.addView(iv, new LinearLayout.LayoutParams(size, size));
        }

        TextView hintTv = new TextView(act);
        hintTv.setTag(TAG_SEARCH_HINT);
        String hint = WexStore.INSTANCE.getString("top_search_hint", "");
        hintTv.setText(hint.isEmpty() ? "搜索" : hint);
        hintTv.setTextSize(14f);
        hintTv.setTextColor(Color.parseColor("#666666"));
        hintTv.setGravity(Gravity.CENTER);
        hintTv.setPadding(dp(density, 6f), 0, 0, 0);
        capsule.addView(hintTv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        outer.addView(capsule, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return outer;
    }

    private Bitmap loadSearchIcon() {
        if (cachedIcon != null) {
            return cachedIcon;
        }
        int px = LucideIcons.toPx(18.0f);
        int color = LucideIcons.colorOf("topbar_search.png");
        Bitmap bmp = LucideIcons.bitmap("topbar_search.png", px, color);
        if (bmp != null) {
            cachedIcon = bmp;
        }
        return bmp;
    }

    private static int dp(float density, float value) {
        return (int) (value * density);
    }

    private void log(String msg) {
        XposedBridge.log("W\u0415\u0425: " + msg);
        try {
            WexStore.INSTANCE.appendLog(msg);
        } catch (Exception ignored) {
        }
    }
}
