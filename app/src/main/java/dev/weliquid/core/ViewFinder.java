package dev.weliquid.core;

import android.view.View;
import android.view.ViewGroup;

import java.util.ArrayDeque;

/** 基于广度优先遍历的宿主 View 查找工具。 */
public final class ViewFinder {
    public static final ViewFinder INSTANCE = new ViewFinder();

    private ViewFinder() {
    }

    public View findListView(View root) {
        return findViewByClassName(root, "ListView");
    }

    public View findViewByClassName(View root, String classNameContains) {
        if (classNameContains == null || root == null) {
            return null;
        }
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.addLast(root);
        while (!queue.isEmpty()) {
            View current = queue.removeFirst();
            if (current.getClass().getName().contains(classNameContains)) {
                return current;
            }
            if (current instanceof ViewGroup group) {
                int count = group.getChildCount();
                for (int i = 0; i < count; i++) {
                    View child = group.getChildAt(i);
                    if (child != null) {
                        queue.addLast(child);
                    }
                }
            }
        }
        return null;
    }

    public View findViewByDesc(View root, String descKeyword) {
        return findViewByDesc(root, descKeyword, null);
    }

    public View findViewByDesc(View root, String descKeyword, Class<?> type) {
        if (descKeyword == null || root == null) {
            return null;
        }
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.addLast(root);
        while (!queue.isEmpty()) {
            View current = queue.removeFirst();
            CharSequence desc = current.getContentDescription();
            if (desc != null && desc.toString().contains(descKeyword)) {
                if (type == null || type.isInstance(current)) {
                    return current;
                }
            }
            if (current instanceof ViewGroup group) {
                int count = group.getChildCount();
                for (int i = 0; i < count; i++) {
                    View child = group.getChildAt(i);
                    if (child != null) {
                        queue.addLast(child);
                    }
                }
            }
        }
        return null;
    }
}
