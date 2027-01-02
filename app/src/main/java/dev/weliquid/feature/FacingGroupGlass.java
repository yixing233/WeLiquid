package dev.weliquid.feature;

import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.TextView;

import java.util.ArrayList;

/** Owned by the visible wallpaper on FacingCreateChatRoomAllInOneUI. */
final class FacingGroupGlass {
    private final ArrayList<MessageMenuCard.Saved> saved = new ArrayList<>();
    private final ArrayList<WallpaperGlass> keys = new ArrayList<>();
    private ViewGroup keypad;
    private boolean dark;
    private int childCount;

    void sync(View root) {
        boolean night = SettingsTheme.isDark(root.getContext());
        if (keypad != null && keypad.isAttachedToWindow() && childCount == keypad.getChildCount() && dark == night) return;
        restore();
        if (!(root.findViewById(0x7f091ef1) instanceof ViewGroup pad) || pad.getChildCount() == 0) return;
        keypad = pad;
        childCount = pad.getChildCount();
        dark = night;
        float dp = pad.getResources().getDisplayMetrics().density;
        int horizontal = Math.round(5 * dp), vertical = Math.round(4 * dp);
        int ink = dark ? 0xfffafafa : 0xff182331;
        ColorStateList colors = new ColorStateList(new int[][]{{-android.R.attr.state_enabled}, {}},
                new int[]{(ink & 0xffffff) | 0x66000000, ink});
        ColorStateList ripple = ColorStateList.valueOf(dark ? 0x42ffffff : 0x29000000);
        // MMKeyBoardView lays out ten Buttons, one ImageButton and thin divider Views.
        // Inset the drawable only, so edge taps and long-press delete still reach the host.
        for (int i = 0; i < childCount; i++) {
            View child = pad.getChildAt(i);
            if (child.getClass() == View.class) {
                save(child).setBackground(null);
                continue;
            }
            if (!(child instanceof Button || child instanceof ImageButton)) continue;
            MessageMenuCard.Saved state = save(child);
            if (child instanceof Button digit) {
                state.writtenText = colors;
                digit.setTextColor(colors);
            } else {
                state.writtenTint = colors;
                ((ImageButton) child).setImageTintList(colors);
            }
            float radius = 15 * dp;
            WallpaperGlass glass = new WallpaperGlass(child, "page_cards", radius, dark).liquid();
            keys.add(glass);
            GradientDrawable mask = new GradientDrawable();
            mask.setCornerRadius(radius);
            mask.setColor(0xffffffff);
            state.setBackground(new InsetDrawable(new RippleDrawable(ripple, glass, mask),
                    horizontal, vertical, horizontal, vertical));
        }
        tintLabels(root.findViewById(0x7f0900d5), ink);
        tintLabels(root.findViewById(0x7f091ef0), ink);
        tintLabels(root.findViewById(0x7f091eef), ink);
        tintLabels(root.findViewById(0x7f091ef4), ink);
    }

    private void tintLabels(View view, int ink) {
        if (view instanceof TextView) save(view).tint(ink);
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) tintLabels(group.getChildAt(i), ink);
        }
    }

    private MessageMenuCard.Saved save(View view) {
        MessageMenuCard.Saved state = new MessageMenuCard.Saved(view);
        saved.add(state);
        return state;
    }

    void restore() {
        for (MessageMenuCard.Saved state : saved) state.restore();
        for (WallpaperGlass glass : keys) glass.release();
        saved.clear();
        keys.clear();
        keypad = null;
    }
}
