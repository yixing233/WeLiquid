package dev.weliquid.feature;

import android.util.TypedValue;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

import dev.weliquid.WexStore;
import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedHelpers;

/** Uses the contact timestamp shown by ContactMoreInfoUIWxContact. */
public final class FriendAddedTime {
    static final String KEY = "contact_added_time";
    private static final int ROW = 0x7e0004c4;
    private static final Executor WORKER = Executors.newSingleThreadExecutor();
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy年M月d日", Locale.CHINA);

    public static void init(ClassLoader loader) {
        XposedHelpers.findAndHookMethod("com.tencent.mm.plugin.profile.ui.NormalProfileHeaderPreference",
                loader, "w", View.class, new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                View header = (View) param.args[0];
                if (header == null || !(header.findViewById(0x7f0915b8) instanceof TextView label)
                        || !(label.getParent() instanceof LinearLayout column)
                        || column.getOrientation() != LinearLayout.VERTICAL) return;
                String username = friend(param.thisObject);
                TextView row = (TextView) column.getTag(ROW);
                if (row != null && username != null && username.equals(row.getTag())) return;
                if (row != null) {
                    row.setTag(null);
                    row.setVisibility(View.GONE);
                }
                if (username == null) return;
                if (row == null) {
                    row = new TextView(label.getContext());
                    row.setVisibility(View.GONE);
                    row.setTextSize(TypedValue.COMPLEX_UNIT_PX, label.getTextSize());
                    row.setTextColor(label.getTextColors());
                    row.setPaddingRelative(label.getPaddingStart(), label.getPaddingTop(),
                            label.getPaddingEnd(), label.getPaddingBottom());
                    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    if (label.getLayoutParams() instanceof LinearLayout.LayoutParams nativeParams)
                        params.topMargin = nativeParams.topMargin;
                    column.addView(row, params);
                    column.setTag(ROW, row);
                }
                row.setTag(username);
                WeakReference<TextView> target = new WeakReference<>(row);
                WORKER.execute(() -> read(loader, username, target));
            }
        });
    }

    private static String friend(Object preference) {
        if (!WexStore.INSTANCE.getBool(KEY, true)) return null;
        try {
            Object contact = XposedHelpers.getObjectField(preference, "K");
            if (contact == null || !Boolean.TRUE.equals(XposedHelpers.callMethod(contact, "r2"))) return null;
            String name = (String) XposedHelpers.callMethod(contact, "d1");
            if (name == null || name.isEmpty() || name.startsWith("gh_") || name.contains("@")) return null;
            return name;
        } catch (Throwable unsupported) { return null; }
    }

    private static void read(ClassLoader loader, String username, WeakReference<TextView> target) {
        try {
            Class<?> store = XposedHelpers.findClass("na5.e", loader);
            Object reader = XposedHelpers.getStaticObjectField(store, "a");
            long seconds = (Long) reader.getClass().getMethod("c", String.class).invoke(reader, username);
            if (seconds <= 0 || seconds > System.currentTimeMillis() / 1000) return;
            String date = DATE.format(Instant.ofEpochSecond(seconds).atZone(ZoneId.systemDefault()));
            TextView row = target.get();
            if (row == null) return;
            row.post(() -> {
                if (!username.equals(row.getTag()) || !WexStore.INSTANCE.getBool(KEY, true)) return;
                row.setText("添加时间：" + date);
                row.setVisibility(View.VISIBLE);
            });
        } catch (Throwable unavailable) {
            // Older hosts may lack the reader or the contact record.
        }
    }
}
