package dev.weliquid.feature;

import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

/** WeChat can rebind either background without replacing the ListView header. */
final class DeviceLoginBanner {
    private static final int PANEL = 0x7f0907eb;
    private static final int CONTENT = 0x7f0907e3;
    private static final int LABEL = 0x7f0907ee;
    private static final int ICON = 0x7f0907e7;

    private final ViewGroup panel;
    private final Drawable surface;
    private ColorDrawable clear;
    private ViewGroup content;
    private Drawable originalPanel, originalContent;

    DeviceLoginBanner(ViewGroup panel, Drawable surface) {
        this.panel = panel;
        this.surface = surface;
    }

    static ViewGroup findContent(ViewGroup list, int headers) {
        // Several unrelated tips share PANEL, sometimes within the same header.
        for (int i = 0; i < headers && i < list.getChildCount(); i++) {
            View header = list.getChildAt(i);
            if (header.getHeight() <= 0
                    || header.getClass().getName().equals("com.tencent.mm.plugin.taskbar.ui.TaskBarContainer")) continue;
            ViewGroup body = visibleContent(header);
            if (body != null) return body;
        }
        return null;
    }

    private static ViewGroup visibleContent(View view) {
        if (!(view instanceof ViewGroup group) || group.getVisibility() != View.VISIBLE) return null;
        if (group.getId() == CONTENT && group.getParent() instanceof ViewGroup panel && panel.getId() == PANEL
                && group.findViewById(LABEL) instanceof TextView && group.findViewById(ICON) != null
                && group.isShown()) return group;
        for (int i = 0; i < group.getChildCount(); i++) {
            ViewGroup body = visibleContent(group.getChildAt(i));
            if (body != null) return body;
        }
        return null;
    }

    void sync(ViewGroup body) {
        if (content != body) {
            restoreContent();
            content = body;
        }
        if (panel.getBackground() != surface) {
            originalPanel = WallpaperUnderlay.originalBackground(panel);
            background(panel, surface);
        }
        // setBackgroundColor can also mutate our ColorDrawable in place.
        if (!ownsContent()) {
            originalContent = WallpaperUnderlay.originalBackground(body);
            clear = new ColorDrawable(0);
            background(body, clear);
        }
    }

    private static void background(View view, Drawable drawable) {
        int l = view.getPaddingLeft(), t = view.getPaddingTop();
        int r = view.getPaddingRight(), b = view.getPaddingBottom();
        view.setBackground(drawable);
        if (l != view.getPaddingLeft() || t != view.getPaddingTop()
                || r != view.getPaddingRight() || b != view.getPaddingBottom()) view.setPadding(l, t, r, b);
    }

    private boolean ownsContent() {
        return clear != null && content.getBackground() == clear && clear.getColor() == 0;
    }

    private void restoreContent() {
        if (ownsContent()) background(content, originalContent);
    }

    void restore() {
        restoreContent();
        if (panel.getBackground() == surface) background(panel, originalPanel);
    }
}
