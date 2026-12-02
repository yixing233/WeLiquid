package dev.weliquid.feature;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedHelpers;
import dev.weliquid.xposed.callbacks.XC_LoadPackage;
import dev.weliquid.WexStore;

/** DexKit 自动适配进度浮层卡片。 */
public final class AdaptProgressCard {
    public static final AdaptProgressCard INSTANCE = new AdaptProgressCard();

    private static final String TAG_CARD = "wex_adapt_card";
    private static final CopyOnWriteArrayList<String> logs = new CopyOnWriteArrayList<>();
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static volatile LinearLayout panel;
    private static TextView statusView;
    private static TextView logView;
    private static volatile boolean done;
    private static volatile boolean okState;
    private static volatile boolean dismissed;
    private static volatile boolean resumeHooked;

    private AdaptProgressCard() {
    }

    public void show(XC_LoadPackage.LoadPackageParam lpparam, String reason) {
        logs.clear();
        done = false;
        okState = false;
        dismissed = false;
        logLine(reason);
        if (resumeHooked) {
            return;
        }
        resumeHooked = true;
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
                        main.post(() -> showPanel(act));
                    } catch (Throwable ignored) {
                    }
                }
            });
        } catch (Throwable ignored) {
        }
    }

    public void logLine(String line) {
        String ts = new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date());
        String entry = "[" + ts + "] " + line;
        logs.add(entry);
        try {
            WexStore.INSTANCE.appendLogForce(entry);
        } catch (Exception ignored) {
        }
        main.post(() -> {
            TextView tv = logView;
            if (tv != null) {
                tv.append(entry + "\n");
                tv.post(() -> {
                    ViewParent parent = tv.getParent();
                    if (parent instanceof ScrollView sv) {
                        sv.fullScroll(View.FOCUS_DOWN);
                    }
                });
            }
        });
    }

    public void finish(boolean ok, String msg) {
        done = true;
        okState = ok;
        logLine((ok ? "✅ " : "❌ ") + msg);
        main.post(() -> {
            TextView tv = statusView;
            if (tv != null) {
                tv.setText(ok ? "✅ 适配完成" : "❌ 适配失败");
                tv.setTextColor(Color.parseColor(ok ? "#4CAF50" : "#FF5252"));
            }
        });
    }

    private void showPanel(Activity act) {
        if (dismissed || act == null || act.getWindow() == null) {
            return;
        }
        View rawDecor = act.getWindow().getDecorView();
        if (!(rawDecor instanceof ViewGroup decor)) {
            return;
        }
        if (decor.findViewWithTag(TAG_CARD) != null) {
            return;
        }

        final float density = act.getResources().getDisplayMetrics().density;
        LinearLayout card = new LinearLayout(act);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setTag(TAG_CARD);
        card.setPadding(dp(density, 20f), dp(density, 18f), dp(density, 20f), dp(density, 18f));
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(Color.parseColor("#F21A1A1A"));
        cardBg.setCornerRadius((float) dp(density, 24f));
        card.setBackground(cardBg);
        card.setElevation((float) dp(density, 8f));

        TextView title = new TextView(act);
        title.setText("WEX自动适配");
        title.setTextSize(20f);
        title.setTextColor(Color.WHITE);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, 0, 0, dp(density, 6f));
        card.addView(title);

        TextView status = new TextView(act);
        if (done) {
            status.setText(okState ? "✅ 适配完成" : "❌ 适配失败");
            status.setTextColor(Color.parseColor(okState ? "#4CAF50" : "#FF5252"));
        } else {
            status.setText("● 适配中…");
            status.setTextColor(Color.parseColor("#FFC107"));
        }
        status.setTextSize(14f);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, 0, 0, dp(density, 12f));
        statusView = status;
        card.addView(status);

        ScrollView scroll = new ScrollView(act);
        GradientDrawable logBg = new GradientDrawable();
        logBg.setColor(Color.parseColor("#33000000"));
        logBg.setCornerRadius((float) dp(density, 14f));
        scroll.setBackground(logBg);
        scroll.setPadding(dp(density, 12f), dp(density, 10f), dp(density, 12f), dp(density, 10f));
        scroll.setVerticalScrollBarEnabled(true);

        TextView logTv = new TextView(act);
        logTv.setTextSize(11f);
        logTv.setTextColor(Color.parseColor("#CCCCCC"));
        logTv.setTypeface(Typeface.MONOSPACE);
        logTv.setLineSpacing(0f, 1.15f);
        if (!logs.isEmpty()) {
            logTv.setText(String.join("\n", logs) + "\n");
        }
        logView = logTv;
        scroll.addView(logTv, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(density, 160f)));
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));

        LinearLayout btnRow = new LinearLayout(act);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.CENTER_VERTICAL);
        btnRow.setPadding(0, dp(density, 14f), 0, 0);

        btnRow.addView(buildButton(act, density, "复制日志", "#2196F3", v -> copyLogs(act)));
        btnRow.addView(buildButton(act, density, "关闭", "#757575", v -> {
            dismissed = true;
            removePanel(decor);
        }));
        btnRow.addView(buildButton(act, density, "重启微信", "#FF9800", v -> forceRestartWechat(act)));
        card.addView(btnRow);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.CENTER;
        lp.leftMargin = dp(density, 24f);
        lp.rightMargin = dp(density, 24f);
        panel = card;
        decor.addView(card, lp);
    }

    private TextView buildButton(Activity act, float density, String label, String colorHex,
                                 View.OnClickListener listener) {
        TextView btn = new TextView(act);
        btn.setText(label);
        btn.setTextSize(13f);
        btn.setTextColor(Color.WHITE);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dp(density, 10f), dp(density, 8f), dp(density, 10f), dp(density, 8f));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(colorHex));
        bg.setCornerRadius((float) dp(density, 14f));
        btn.setBackground(bg);
        btn.setClickable(true);
        btn.setOnClickListener(listener);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = dp(density, 4f);
        lp.rightMargin = dp(density, 4f);
        btn.setLayoutParams(lp);
        return btn;
    }

    private void removePanel(ViewGroup decor) {
        LinearLayout current = panel;
        if (current != null && decor != null) {
            decor.removeView(current);
        }
        panel = null;
        statusView = null;
        logView = null;
    }

    private void copyLogs(Activity act) {
        try {
            ClipboardManager cm = (ClipboardManager) act.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("WEX适配日志", String.join("\n", logs)));
            }
            ImagePicker.INSTANCE.toast(act, "日志已复制");
        } catch (Exception ignored) {
        }
    }

    private void forceRestartWechat(Activity act) {
        try {
            Intent launch = act.getPackageManager().getLaunchIntentForPackage(act.getPackageName());
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                PendingIntent pending = PendingIntent.getActivity(
                        act, 0, launch, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                AlarmManager am = (AlarmManager) act.getSystemService(Context.ALARM_SERVICE);
                if (am != null) {
                    am.set(AlarmManager.RTC, System.currentTimeMillis() + 1500L, pending);
                }
            }
            main.postDelayed(() -> Process.killProcess(Process.myPid()), 300L);
        } catch (Exception ignored) {
            Process.killProcess(Process.myPid());
        }
    }

    private static int dp(float density, float value) {
        return (int) (value * density);
    }
}
