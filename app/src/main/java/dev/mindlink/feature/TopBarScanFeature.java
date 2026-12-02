package dev.mindlink.feature;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import dev.mindlink.xposed.XC_MethodHook;
import dev.mindlink.xposed.XposedBridge;
import dev.mindlink.xposed.XposedHelpers;
import dev.mindlink.xposed.callbacks.XC_LoadPackage;
import dev.mindlink.WexStore;
import dev.mindlink.core.ViewFinder;

/** 首页顶部快捷工具栏卡片。 */
public final class TopBarScanFeature {
    public static final TopBarScanFeature INSTANCE = new TopBarScanFeature();

    private static final String TAG = "wex_top_tools";
    private static final String KEY = "top_scan_enabled";

    private static final class ToolItem {
        final String name;
        final String key;
        final boolean def;
        final String ui;
        final Map<String, String> extras;
        final Map<String, Integer> extrasInt;
        final boolean customJump;

        ToolItem(String name, String key, boolean def, String ui,
                 Map<String, String> extras, Map<String, Integer> extrasInt, boolean customJump) {
            this.name = name;
            this.key = key;
            this.def = def;
            this.ui = ui;
            this.extras = extras;
            this.extrasInt = extrasInt;
            this.customJump = customJump;
        }
    }

    private static final List<ToolItem> TOOLS = Arrays.asList(
            new ToolItem("扫一扫", "tool_scan", true,
                    "com.tencent.mm.plugin.scanner.ui.BaseScanUI", null, null, false),
            new ToolItem("发起群聊", "tool_group", false,
                    "com.tencent.mm.ui.mvvm.MvvmContactListUI", null,
                    Collections.singletonMap("scene", 7), true),
            new ToolItem("二维码名片", "tool_qrcode", false,
                    "com.tencent.mm.plugin.setting.ui.setting.SelfQRCodeUI", null, null, false),
            new ToolItem("收付款", "tool_pay", false,
                    "com.tencent.mm.plugin.offline.ui.WalletOfflineEntranceUI",
                    Collections.singletonMap("key_from_scene", "offline"), null, false),
            new ToolItem("添加朋友", "tool_friend", false,
                    "com.tencent.mm.plugin.subapp.ui.pluginapp.AddMoreFriendsUI", null, null, false)
    );

    private TopBarScanFeature() {
    }

    public void init(XC_LoadPackage.LoadPackageParam lpparam) {
        if (!WexStore.INSTANCE.getBool(KEY, false)) {
            return;
        }
        try {
            XposedHelpers.findAndHookMethod(Activity.class, "onResume", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        if (!(param.thisObject instanceof Activity act)) {
                            return;
                        }
                        if (!"com.tencent.mm.ui.LauncherUI".equals(act.getClass().getName())) {
                            return;
                        }
                        if (!WexStore.INSTANCE.getBool(KEY, false)) {
                            return;
                        }
                        View decor = act.getWindow() != null ? act.getWindow().getDecorView() : null;
                        if (decor != null) {
                            decor.post(() -> {
                                try {
                                    insertToolsCard(act);
                                } catch (Throwable ignored) {
                                }
                            });
                        }
                    } catch (Throwable ignored) {
                    }
                }
            });
            log("快捷工具: Hook已注册");
        } catch (Throwable e) {
            log("快捷工具: Hook注册失败 " + e.getMessage());
        }
    }

    private void insertToolsCard(Activity act) {
        if (act == null || act.getWindow() == null) {
            return;
        }
        View rawDecor = act.getWindow().getDecorView();
        if (!(rawDecor instanceof ViewGroup decor)) {
            return;
        }
        if (decor.findViewWithTag(TAG) != null) {
            return;
        }
        View listView = ViewFinder.INSTANCE.findListView(decor);
        if (listView == null || listView.findViewWithTag(TAG) != null) {
            return;
        }

        List<ToolItem> enabled = new ArrayList<>();
        for (ToolItem tool : TOOLS) {
            if (WexStore.INSTANCE.getBool(tool.key, tool.def)) {
                enabled.add(tool);
            }
        }
        if (enabled.isEmpty()) {
            return;
        }

        final float density = act.getResources().getDisplayMetrics().density;
        HorizontalScrollView scrollView = new HorizontalScrollView(act) {
            private float downX;
            private float downY;
            private boolean horiz;
            private boolean vert;

            @Override
            public boolean onInterceptTouchEvent(MotionEvent ev) {
                if (ev == null) {
                    return super.onInterceptTouchEvent(ev);
                }
                int action = ev.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    downX = ev.getX();
                    downY = ev.getY();
                    horiz = false;
                    vert = false;
                } else if (action == MotionEvent.ACTION_MOVE) {
                    float dx = Math.abs(ev.getX() - downX);
                    float dy = Math.abs(ev.getY() - downY);
                    if (!horiz && dx > dy && dx > dp(density, 6f)) {
                        horiz = true;
                        ViewParent parent = getParent();
                        if (parent != null) {
                            parent.requestDisallowInterceptTouchEvent(true);
                        }
                        return true;
                    }
                    if (!vert && dy > dx * 1.5f && dy > dp(density, 10f)) {
                        vert = true;
                        ViewParent parent = getParent();
                        if (parent != null) {
                            parent.requestDisallowInterceptTouchEvent(false);
                        }
                    }
                }
                return super.onInterceptTouchEvent(ev);
            }
        };
        scrollView.setHorizontalScrollBarEnabled(false);
        scrollView.setFillViewport(false);
        scrollView.setTag(TAG);
        scrollView.setPadding(dp(density, 16f), dp(density, 4f), dp(density, 16f), dp(density, 4f));

        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        for (final ToolItem tool : enabled) {
            TextView chip = new TextView(act);
            chip.setText(tool.name);
            chip.setTextSize(13f);
            chip.setTextColor(Color.parseColor("#666666"));
            chip.setGravity(Gravity.CENTER);
            chip.setSingleLine(true);
            chip.setPadding(dp(density, 14f), dp(density, 6f), dp(density, 14f), dp(density, 6f));

            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.parseColor("#F2F2F2"));
            bg.setCornerRadius((float) dp(density, 16f));
            chip.setBackground(bg);
            chip.setClickable(true);
            chip.setOnClickListener(v -> {
                try {
                    if (tool.customJump) {
                        launchGroupChat(act);
                    } else {
                        Intent intent = new Intent();
                        intent.setClassName(act, tool.ui);
                        if (tool.extras != null) {
                            for (Map.Entry<String, String> entry : tool.extras.entrySet()) {
                                intent.putExtra(entry.getKey(), entry.getValue());
                            }
                        }
                        if (tool.extrasInt != null) {
                            for (Map.Entry<String, Integer> entry : tool.extrasInt.entrySet()) {
                                intent.putExtra(entry.getKey(), entry.getValue());
                            }
                        }
                        act.startActivity(intent);
                    }
                    log("快捷工具: 已跳转 " + tool.name);
                } catch (Throwable e) {
                    log("快捷工具: 跳转失败 " + tool.name + " " + e.getMessage());
                }
            });

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, dp(density, 8f), 0);
            row.addView(chip, lp);
        }

        scrollView.addView(row, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        try {
            Method addHeader = listView.getClass().getMethod("addHeaderView", View.class, Object.class, boolean.class);
            addHeader.invoke(listView, scrollView, null, Boolean.FALSE);
            log("快捷工具: 已插入列表顶部(" + enabled.size() + "个)");
        } catch (Throwable e) {
            log("快捷工具: 插入失败 " + e.getMessage());
        }
    }

    private void launchGroupChat(Activity act) {
        Intent intent = new Intent();
        intent.setClassName(act, "com.tencent.mm.ui.mvvm.MvvmContactListUI");
        intent.putExtra("titile", "发起群聊");
        intent.putExtra("scene", 7);
        intent.putExtra("list_type", 0);
        intent.putExtra("menu_mode", 2);
        intent.putExtra("recommend_chatroom", true);
        intent.putExtra("from_create_group_scene", 1);
        intent.putExtra("KShowSelectExistChatroom", true);
        intent.putExtra("KShowFaceToFace", true);
        intent.putStringArrayListExtra("key_intent_action_uic_list", new ArrayList<>(Arrays.asList(
                "hk5.i1", "hk5.l1", "rl5.q", "hk5.r", "rl5.c0", "rl5.h0", "hk5.r0",
                "jk5.f", "jk5.t4", "hk5.i", "jk5.w3", "jk5.n4", "jk5.s", "jk5.j3",
                "jk5.p3", "jk5.y2", "jk5.n2")));
        act.startActivity(intent);
    }

    private static int dp(float density, float value) {
        return (int) (value * density);
    }

    private void log(String msg) {
        XposedBridge.log("WEX: " + msg);
        try {
            WexStore.INSTANCE.appendLog(msg);
        } catch (Exception ignored) {
        }
    }
}
