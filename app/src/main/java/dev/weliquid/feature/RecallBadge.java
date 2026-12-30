package dev.weliquid.feature;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import java.util.*;

/** Keep only opaque identifiers; never change the message or its layout. */
final class RecallBadge extends Drawable implements View.OnLayoutChangeListener {
    static volatile boolean enabled;
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final Map<View, Key> rows = new WeakHashMap<>();
    private static final Map<View, RecallBadge> badges = new WeakHashMap<>();
    private static final LinkedHashSet<String> saved = new LinkedHashSet<>();
    private static SharedPreferences prefs;
    private record Key(String account, String session, long id) {
        String token() {
            return UUID.nameUUIDFromBytes((account + "\n" + session + "\n" + id)
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
        }
    }

    static void configure(Context context, boolean on) {
        enabled = on;
        main.post(() -> {
            if (enabled && prefs == null && context != null) {
                prefs = context.getSharedPreferences("weliquid_recall_marks", Context.MODE_PRIVATE);
                String list = prefs.getString("ids", "");
                if (!list.isEmpty()) Collections.addAll(saved, list.split(","));
                for (var entry : rows.entrySet()) show(entry.getKey(), entry.getValue());
            } else if (!enabled) {
                for (View row : new ArrayList<>(rows.keySet())) clear(row);
            }
        });
    }

    static void mark(String session, long id) {
        Key key = new Key(SelfProfile.wxid(), session, id);
        main.post(() -> {
            if (!enabled) return;
            saved.add(key.token());
            while (saved.size() > 1024) saved.remove(saved.iterator().next());
            if (prefs != null && !key.account.isEmpty()) prefs.edit().putString("ids", String.join(",",saved)).apply();
            for (var entry : rows.entrySet()) if (key.equals(entry.getValue())) show(entry.getKey(), key);
        });
    }

    static void bind(View row, String session, long id) {
        if (session == null || id <= 0) return;
        Key key = new Key(SelfProfile.wxid(), session, id);
        rows.put(row, key);
        show(row, key);
    }

    private static void show(View row, Key key) {
        if (row == null || saved.isEmpty() || badges.containsKey(row) || !saved.contains(key.token())) return;
        RecallBadge badge = new RecallBadge(row);
        badges.put(row, badge);
        row.getOverlay().add(badge);
        row.addOnLayoutChangeListener(badge);
        badge.setBounds(0, 0, row.getWidth(), row.getHeight());
    }

    static void clear(View row) {
        rows.remove(row);
        RecallBadge badge = badges.remove(row);
        if (badge == null) return;
        row.removeOnLayoutChangeListener(badge);
        row.getOverlay().remove(badge);
    }

    private final java.lang.ref.WeakReference<View> owner;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    private static final String LABEL = "已拦截";
    private static final int[] IDS = {0x7f090f5b, 0x7f090f51, 0x7f090f5c};
    private RecallBadge(View row) {
        owner = new java.lang.ref.WeakReference<>(row);
        dp = row.getResources().getDisplayMetrics().density;
        paint.setColor(0xffed424c);
        paint.setTextSize(10*dp);
    }
    @Override public void onLayoutChange(View v,int l,int t,int r,int b,int ol,int ot,int or,int ob) {
        setBounds(0, 0, r-l, b-t);
        invalidateSelf();
    }
    @Override public void draw(Canvas canvas) {
        View row = owner.get();
        if (row == null || !enabled) return;
        View bubble = ChatMessageCards.bubbleFor(row);
        if (bubble == null) bubble = ChatMessageCards.nativeSurface(row);
        if (bubble == null) for (int id : IDS) {
            View child = row.findViewById(id);
            if (child != null && child.isShown() && child.getWidth() > 0) { bubble = child; break; }
        }
        if (bubble == null || !bubble.isShown()) return;
        float x = bubble.getWidth(), y = bubble.getHeight();
        for (View v = bubble; v != row; ) {
            if (!(v.getParent() instanceof View parent)) return;
            x += v.getX() - parent.getScrollX(); y += v.getY() - parent.getScrollY();
            v = parent;
        }
        float limit = row.getWidth() - paint.measureText(LABEL) - 2*dp;
        if (x + 3*dp > limit && row.getHeight()-y >= paint.getTextSize()) y += paint.getTextSize();
        canvas.drawText(LABEL, Math.min(limit,x+3*dp), Math.min(row.getHeight()-paint.descent(), y), paint);
    }
    @Override public void setAlpha(int a) { paint.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter f) { paint.setColorFilter(f); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
