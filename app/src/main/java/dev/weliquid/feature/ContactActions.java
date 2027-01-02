package dev.weliquid.feature;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedHelpers;

final class ContactActions {
    private static final int REMARK_MENU = 0x7e031031;
    private static final int CONTACTS_DETAIL = -4;

    private ContactActions() {}

    static void remark(ClassLoader loader) {
        XposedHelpers.findAndHookMethod("com.tencent.mm.plugin.profile.ui.ContactInfoUI", loader,
                "onResume", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                if (param.hasThrowable()) return;
                Activity profile = (Activity) param.thisObject;
                View decor = profile.getWindow().getDecorView();
                RemarkButton previous = (RemarkButton) decor.getTag(REMARK_MENU);
                Object contact = XposedHelpers.getObjectField(profile, "n");
                String user = contact == null ? null : (String) XposedHelpers.callMethod(contact, "d1");
                if (user == null || user.isEmpty() || user.contains("@") || user.startsWith("gh_")
                        || user.equals(SelfProfile.wxid()) || !Boolean.TRUE.equals(XposedHelpers.callMethod(contact, "r2"))) {
                    if (previous != null) previous.remove();
                    return;
                }
                if (previous != null && user.equals(previous.user)) return;
                if (previous != null) previous.remove();
                RemarkButton button = new RemarkButton(profile, user);
                button.setOnClickListener(view -> {
                    try {
                        Object current = XposedHelpers.getObjectField(profile, "n");
                        if (!user.equals(XposedHelpers.callMethod(current, "d1"))) return;
                        openEditor(profile, current, user, loader);
                    } catch (Throwable error) {
                        Toast.makeText(profile, "无法打开备注编辑页，请从朋友资料中编辑", Toast.LENGTH_SHORT).show();
                    }
                });
                decor.setTag(REMARK_MENU, button);
                decor.getViewTreeObserver().addOnPreDrawListener(button);
            }
        });
    }

    // Text option menus are appended after the overflow action by WeChat. Anchor a
    // separate child to the actual overflow icon so its native hit target stays intact.
    private static final class RemarkButton extends View implements ViewTreeObserver.OnPreDrawListener {
        private static final String LABEL = "备注";
        final String user;
        private final View decor;
        private final float dp;
        private final boolean dark;
        private final WallpaperGlass glass;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF bounds = new RectF();
        private final int[] at = new int[2], origin = new int[2];
        private View more;

        RemarkButton(Activity profile, String user) {
            super(profile);
            this.user = user;
            decor = profile.getWindow().getDecorView();
            dp = getResources().getDisplayMetrics().density;
            dark = SettingsTheme.isDark(profile);
            glass = new WallpaperGlass(this, "native_top", 20 * dp, dark).liquid();
            setContentDescription(LABEL);
            paint.setTextAlign(Paint.Align.CENTER);
            float textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 15, getResources().getDisplayMetrics());
            paint.setTextSize(Math.min(textSize, 22 * dp));
            setFocusable(true);
            setVisibility(INVISIBLE);
        }

        @Override public CharSequence getAccessibilityClassName() {
            return android.widget.Button.class.getName();
        }

        @Override public boolean onPreDraw() {
            if (more == null || !more.isAttachedToWindow() || !more.isShown() || getParent() == null) {
                setVisibility(INVISIBLE);
                if (!(NativeTopBarCards.findTopBar(decor) instanceof ViewGroup bar)) return true;
                var icons = NativeTopBarCards.iconTargets(bar);
                if (icons.size() < 2) return true;
                more = icons.get(icons.size() - 1);
                if (getParent() != bar) {
                    if (getParent() instanceof ViewGroup old) old.removeView(this);
                    bar.addView(this, Math.round(66 * dp), Math.round(40 * dp));
                    return true;
                }
            }
            if (!(getParent() instanceof ViewGroup bar) || getWidth() == 0) return true;
            bar.getLocationInWindow(origin);
            more.getLocationInWindow(at);
            float center = at[0] - origin[0] + (more.getWidth() + more.getPaddingLeft() - more.getPaddingRight()) / 2f;
            float radius = Math.min(24 * dp, bar.getHeight() / 2f - 4 * dp);
            setX(center - radius - 8 * dp - getWidth());
            setY((bar.getHeight() + bar.getPaddingTop() - bar.getPaddingBottom() - getHeight()) / 2f);
            setVisibility(VISIBLE);
            return true;
        }

        @Override protected void onDraw(Canvas canvas) {
            bounds.set(0, 0, getWidth(), getHeight());
            float radius = getHeight() / 2f;
            if (!glass.paint(canvas, bounds, null)) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(dark ? 0xcc383a40 : 0xddeef2f6);
                canvas.drawRoundRect(bounds, radius, radius, paint);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp);
            paint.setColor(isPressed() ? 0xffb1c6db : 0xbfffffff);
            bounds.inset(dp / 2, dp / 2);
            canvas.drawRoundRect(bounds, radius, radius, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(dark ? 0xfffafafa : 0xff202124);
            float baseline = bounds.centerY() - (paint.ascent() + paint.descent()) / 2f;
            canvas.drawText(LABEL, bounds.centerX(), baseline, paint);
        }

        @Override protected void onDetachedFromWindow() {
            glass.release();
            super.onDetachedFromWindow();
        }

        void remove() {
            decor.getViewTreeObserver().removeOnPreDrawListener(this);
            if (getParent() instanceof ViewGroup parent) parent.removeView(this);
            decor.setTag(REMARK_MENU, null);
        }
    }

    private static void openEditor(Activity profile, Object contact, String user, ClassLoader loader) {
        // Match ContactMoreInfoUI's friend branch, including its VAS routing and label context.
        Intent edit = new Intent(profile.getIntent()).putExtra("Contact_User", user)
                .putExtra("view_mode", true).putExtra("scroll_to", 0);
        try {
            Class<?> services = XposedHelpers.findClass("pa5.n0", loader);
            Object profileService = XposedHelpers.callStaticMethod(services, "c", XposedHelpers.findClass("ft.q2", loader));
            XposedHelpers.callMethod(XposedHelpers.getObjectField(profileService, "d"), "m", edit, profile);
        } catch (Throwable unavailable) {
            Intent fallback = new Intent().setClassName(profile, "com.tencent.mm.ui.contact.ModRemarkNameUI")
                    .putExtra("Contact_User", user).putExtra("Contact_mode_name_type", 0)
                    .putExtra("Contact_ModStrangerRemark", false)
                    .putExtra("Contact_Nick", (String) XposedHelpers.callMethod(contact, "M0"))
                    .putExtra("Contact_RemarkName", (String) XposedHelpers.callMethod(contact, "w0"));
            profile.startActivity(fallback);
        }
    }

    static void search(ClassLoader loader) {
        // HomeUI supplies the selected tab when the original magnifier is pressed.
        XposedHelpers.findAndHookMethod("q50.g0", loader, "kj", Activity.class, int.class, new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                if (!Integer.valueOf(1).equals(param.args[1]) || !(param.args[0] instanceof Activity activity)
                        || !activity.getClass().getName().equals("com.tencent.mm.ui.LauncherUI")) return;
                Intent search = new Intent().setClassName(activity, "com.tencent.mm.plugin.fts.ui.FTSDetailUI")
                        .putExtra("detail_type", CONTACTS_DETAIL).putExtra("detail_query", "")
                        .putExtra("Search_Scene", 2).putExtra("from_tab_index", 1);
                try {
                    activity.startActivity(search);
                    param.setResult(null);
                } catch (android.content.ActivityNotFoundException unavailable) {
                    // A host without FTSDetailUI can still launch its original search.
                }
            }
        });
        XposedHelpers.findAndHookMethod("com.tencent.mm.ui.contact.address.MvvmAddressUIFragment",
                loader, "m0", Bundle.class, new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                if (param.hasThrowable()) return;
                Object fragment = param.thisObject;
                View bar = (View) XposedHelpers.getObjectField(fragment, "q");
                if (bar != null) bar.setVisibility(View.GONE);
                View friends = (View) XposedHelpers.getObjectField(fragment, "r");
                if (friends != null && friends.getParent() instanceof LinearLayout header
                        && header.getOrientation() == LinearLayout.VERTICAL) mergeEntrances(fragment, header);
            }
        });
    }

    private static void mergeEntrances(Object fragment, LinearLayout header) {
        // New friends can expand to a live request preview. Keep that row at full width.
        String[] fields = { "u", "w", "s", "t" };
        View[] entries = new View[fields.length];
        LinearLayout[] bodies = new LinearLayout[fields.length];
        TextView[] labels = new TextView[fields.length];
        for (int i = 0; i < fields.length; i++) {
            View entry = (View) XposedHelpers.getObjectField(fragment, fields[i]);
            if (entry == null || entry.getParent() != header
                    || !(entry.findViewById(i < 2 ? 0x7f090285 : 0x7f0908eb) instanceof LinearLayout body)
                    || body.getChildCount() != 2 || !(body.getParent() instanceof LinearLayout)
                    || !(body.findViewById(i < 2 ? 0x7f090287 : 0x7f090c75) instanceof TextView label)
                    || !(label.getParent() instanceof LinearLayout)) return;
            entries[i] = entry;
            bodies[i] = body;
            labels[i] = label;
        }
        // Business buttons can be hidden asynchronously. Recompute weights with the native layout.
        LinearLayout row = new LinearLayout(header.getContext()) {
            private final ViewTreeObserver.OnPreDrawListener divider = () -> {
                // BizContactEntranceView rebinds the last-row rule to either container
                // after the service account visibility check completes.
                LinearLayout service = bodies[3];
                View caption = service.getChildAt(1);
                if (service.getBackground() != null) service.setBackground(null);
                if (caption != null && caption.getBackground() != null) caption.setBackground(null);
                return true;
            };

            @Override protected void onAttachedToWindow() {
                super.onAttachedToWindow();
                getViewTreeObserver().addOnPreDrawListener(divider);
            }

            @Override protected void onDetachedFromWindow() {
                getViewTreeObserver().removeOnPreDrawListener(divider);
                super.onDetachedFromWindow();
            }

            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                for (int i = 0; i < entries.length; i++) {
                    if (bodies[i].getParent() instanceof View button && entries[i].getVisibility() != button.getVisibility()) {
                        entries[i].setVisibility(button.getVisibility());
                    }
                }
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        row.setBaselineAligned(false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(row, header.indexOfChild(entries[0]), new LinearLayout.LayoutParams(-1, -2));
        float density = header.getResources().getDisplayMetrics().density;
        int gap = Math.round(5 * density);
        int size = Math.round(32 * density);
        for (int i = 0; i < entries.length; i++) {
            View entry = entries[i];
            LinearLayout body = bodies[i];
            LinearLayout button = (LinearLayout) body.getParent();
            button.setBackground(null);
            button.setPadding(0, 0, 0, 0);
            body.setBackground(null);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setGravity(Gravity.CENTER);
            body.setPadding(0, 2 * gap, 0, 2 * gap);
            body.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
            body.getChildAt(0).setLayoutParams(new LinearLayout.LayoutParams(size, size));
            View caption = body.getChildAt(1);
            caption.setBackground(null);
            caption.setPadding(0, gap, 0, 0);
            caption.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
            labels[i].setGravity(Gravity.CENTER);
            labels[i].setPadding(0, 0, 0, 0);
            labels[i].setTextSize(13);
            labels[i].setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
            header.removeView(entry);
            row.addView(entry, new LinearLayout.LayoutParams(0, -2, 1f));
        }
    }
}
