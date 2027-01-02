package dev.weliquid.feature;

import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;

/** In-place galleries share LauncherUI's window and leave the chat underneath shown. */
final class ChatMediaOverlay {
    private static final int GALLERY_ROOT = 0x7f09176c, GALLERY_PAGER = 0x7f0932ed;
    private static final int GALLERY_CONTROLS = 0x7f09177b;

    private ChatMediaOverlay() { }

    static boolean visible(View root) {
        View gallery = root.findViewById(GALLERY_ROOT);
        return gallery != null && gallery.isShown() && gallery.getAlpha() > 0f
                && (gallery.findViewById(GALLERY_PAGER) != null || gallery.findViewById(GALLERY_CONTROLS) != null)
                && gallery.getGlobalVisibleRect(new Rect());
    }

    static boolean covers(View list, int x, int y, Rect area) {
        View root = list.getRootView();
        if (visible(root)) return true;
        // A viewer can occupy a sibling fragment before its operation layer inflates.
        for (View child = list; child.getParent() instanceof ViewGroup parent; child = parent) {
            int index = parent.indexOfChild(child);
            for (int i = parent.getChildCount() - 1; i > index; i--) {
                View above = parent.getChildAt(i);
                if (above.getZ() >= child.getZ() && intercepts(above, root, x, y, area)) return true;
            }
        }
        return false;
    }

    private static boolean intercepts(View view, View root, int x, int y, Rect area) {
        if (view.getVisibility() != View.VISIBLE || view.getAlpha() <= 0f
                || view.getWidth() < root.getWidth() * .85f || view.getHeight() < root.getHeight() * .7f
                || !view.getGlobalVisibleRect(area) || !area.contains(x, y)) return false;
        String type = view.getClass().getSimpleName();
        if (view.isClickable() || view.getId() == GALLERY_PAGER || type.endsWith("ViewPager")
                || type.contains("Gallery") || type.contains("MultiTouchImage") || type.endsWith("PhotoView")) return true;
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                if (intercepts(group.getChildAt(i), root, x, y, area)) return true;
            }
        }
        return false;
    }
}
