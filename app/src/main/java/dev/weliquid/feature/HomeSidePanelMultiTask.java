package dev.weliquid.feature;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.AbsListView;
import android.widget.ImageView;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import dev.weliquid.xposed.XposedBridge;

/**
 * 微信原生「浮窗（MultiTask）」宿主桥接层。
 *
 * 通过稳定的非混淆类名与原生资源名探测首页顶栏入口与 MultiTask 浮窗列表，
 * 将当前浮窗条目暴露给左侧栏并在侧栏关闭后把点击转发到原生视图。
 */
final class HomeSidePanelMultiTask {

    static final String TOOLBAR = "androidx.appcompat.widget.Toolbar";
    static final String CHATTING = "com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout";
    static final String MULTITASK_PANEL = "com.tencent.mm.plugin.multitask.ui.MultiTaskPanelContainer";
    static final String MULTITASK_LIST = "com.tencent.mm.plugin.multitask.ui.panel.OverScrollMultiTaskRecyclerView";
    static final String MULTITASK_CARD_FRAME = "com.tencent.mm.plugin.multitask.ui.minusscreen.view.MinusScreenRoundFrameLayout";
    private static final String ID_UP_INDICATOR = "actionbar_up_indicator";
    private static final String ID_UP_INDICATOR_BTN = "actionbar_up_indicator_btn";
    private static final String TAG = "WEX: 侧栏浮窗: ";
    private static final int MAX_ITEMS = 12;
    private static final int TREE_SCAN_LIMIT = 1024;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private HomeSidePanelMultiTask() {
    }

    static final class Item {
        final int index;
        final String title;
        final String subtitle;
        final Bitmap icon;
        final WeakReference<View> target;

        Item(int index, String title, String subtitle, Bitmap icon, View target) {
            this.index = index;
            this.title = title;
            this.subtitle = subtitle;
            this.icon = icon;
            this.target = target == null ? null : new WeakReference<>(target);
        }
    }

    static final class State {
        static final State EMPTY = new State(false, 0, Collections.<Item>emptyList());

        final boolean available;
        final int count;
        final List<Item> items;

        State(boolean available, int count, List<Item> items) {
            this.available = available;
            this.count = count;
            this.items = Collections.unmodifiableList(items);
        }
    }

    /** 采集当前 LauncherUI 浮窗入口与浮窗列表快照，异常时安全降级为空状态。 */
    static State capture(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return State.EMPTY;
        }
        try {
            Window window = activity.getWindow();
            View decor = window == null ? null : window.getDecorView();
            if (decor == null) {
                return State.EMPTY;
            }
            View nativeEntry = findNativeEntry(activity);
            ViewGroup list = findMultiTaskList(decor);
            List<Item> items = new ArrayList<>();
            if (list != null) {
                int childCount = list.getChildCount();
                for (int i = 0; i < childCount && items.size() < MAX_ITEMS; i++) {
                    View child = list.getChildAt(i);
                    if (child == null || !hasCardFrame(child)) {
                        continue;
                    }
                    Item item = extractItem(child, items.size());
                    if (item != null) {
                        items.add(item);
                    }
                }
            }
            boolean available = nativeEntry != null || !items.isEmpty();
            if (!available) {
                return State.EMPTY;
            }
            return new State(true, items.size(), items);
        } catch (Throwable error) {
            log("采集浮窗失败 " + error.getClass().getSimpleName());
            return State.EMPTY;
        }
    }

    /** 查找首页顶栏左侧被资料卡遮挡的原生浮窗入口按钮（忽略 alpha=0 遮挡保护）。 */
    static View findNativeEntry(Activity activity) {
        View[] pair = findNativePair(activity);
        return selectPreferred(pair[0], pair[1]);
    }

    /** 下一帧关闭抽屉并点击微信原生顶栏浮窗入口。 */
    static void openPanel(final Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                if (activity.isFinishing() || activity.isDestroyed()) {
                    return;
                }
                try {
                    View[] pair = findNativePair(activity);
                    View preferred = selectPreferred(pair[0], pair[1]);
                    if (preferred != null && preferred.performClick()) {
                        return;
                    }
                    View secondary = preferred == pair[0] ? pair[1] : pair[0];
                    if (secondary != null && isCandidateEntry(secondary) && secondary.performClick()) {
                        return;
                    }
                } catch (Throwable error) {
                    log("打开浮窗面板失败 " + error.getClass().getSimpleName());
                }
                toast(activity, "当前没有浮窗");
            }
        });
    }

    /** 点击单个浮窗条目直达页面；条目失效时自动降级为打开原生浮窗面板。 */
    static void openItem(final Activity activity, final State state, final int index) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                if (activity.isFinishing() || activity.isDestroyed()) {
                    return;
                }
                try {
                    Item targetItem = findItem(state, index);
                    View target = targetItem == null || targetItem.target == null
                            ? null : targetItem.target.get();
                    if (target != null && target.isAttachedToWindow() && target.performClick()) {
                        return;
                    }
                } catch (Throwable error) {
                    log("打开浮窗项失败 " + error.getClass().getSimpleName());
                }
                openPanel(activity);
            }
        });
    }

    /** 判断微信原生浮窗面板当前是否已横向滑出展开，防止与侧栏边缘手势叠加冲突。 */
    static boolean isExpandedMultiTask(View view, View decor, boolean decorAttached, Rect bounds) {
        if (view == null || !MULTITASK_LIST.equals(view.getClass().getName())) {
            return false;
        }
        if (decorAttached) {
            if (!view.isAttachedToWindow() || !view.getGlobalVisibleRect(bounds)) {
                return false;
            }
            int decorWidth = decor == null ? 0 : decor.getWidth();
            int visibleWidth = bounds.right - bounds.left;
            return decorWidth > 0 ? visibleWidth >= decorWidth / 3 : visibleWidth > 0;
        }
        return view.getWidth() > 0 && view.getHeight() > 0 && view.getLeft() >= 0;
    }

    private static Item findItem(State state, int index) {
        if (state == null) {
            return null;
        }
        for (Item item : state.items) {
            if (item.index == index) {
                return item;
            }
        }
        return null;
    }

    private static View[] findNativePair(Activity activity) {
        if (activity == null) {
            return new View[]{null, null};
        }
        Window window = activity.getWindow();
        View decor = window == null ? null : window.getDecorView();
        if (decor == null) {
            return new View[]{null, null};
        }
        int btnId = resolveId(activity, decor, ID_UP_INDICATOR_BTN);
        int indicatorId = resolveId(activity, decor, ID_UP_INDICATOR);
        if (btnId == 0 && indicatorId == 0) {
            return new View[]{null, null};
        }
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(decor);
        for (int visited = 0; !queue.isEmpty() && visited < TREE_SCAN_LIMIT; visited++) {
            View view = queue.removeFirst();
            String name = view.getClass().getName();
            if (CHATTING.equals(name) || view instanceof AbsListView) {
                continue;
            }
            if (isToolbar(view.getClass()) && view instanceof ViewGroup) {
                View btn = btnId != 0 ? view.findViewById(btnId) : null;
                View indicator = indicatorId != 0 ? view.findViewById(indicatorId) : null;
                if (btn != null || indicator != null) {
                    return new View[]{btn, indicator};
                }
            }
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) {
                    View child = group.getChildAt(i);
                    if (child != null) {
                        queue.addLast(child);
                    }
                }
            }
        }
        return new View[]{null, null};
    }

    private static View selectPreferred(View btn, View indicator) {
        if (isVisibleWithListener(btn)) {
            return btn;
        }
        if (isVisibleWithListener(indicator)) {
            return indicator;
        }
        if (isVisibleClickable(btn)) {
            return btn;
        }
        if (isVisibleClickable(indicator)) {
            return indicator;
        }
        return null;
    }

    private static boolean isCandidateEntry(View view) {
        return isVisibleWithListener(view) || isVisibleClickable(view);
    }

    private static boolean isVisibleWithListener(View view) {
        return view != null && view.getVisibility() == View.VISIBLE && view.hasOnClickListeners();
    }

    private static boolean isVisibleClickable(View view) {
        return view != null && view.getVisibility() == View.VISIBLE && view.isClickable();
    }

    private static int resolveId(Activity activity, View decor, String name) {
        int id = activity.getResources().getIdentifier(name, "id", activity.getPackageName());
        if (id != 0) {
            return id;
        }
        id = decor.getResources().getIdentifier(name, "id", "com.tencent.mm");
        return id;
    }

    private static boolean isToolbar(Class<?> type) {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            if (TOOLBAR.equals(current.getName())) {
                return true;
            }
        }
        return false;
    }

    private static ViewGroup findMultiTaskList(View decor) {
        ViewGroup fallback = null;
        boolean insidePanel = false;
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(decor);
        for (int visited = 0; !queue.isEmpty() && visited < TREE_SCAN_LIMIT; visited++) {
            View view = queue.removeFirst();
            String name = view.getClass().getName();
            if (CHATTING.equals(name) || view instanceof AbsListView) {
                continue;
            }
            if (MULTITASK_LIST.equals(name) && view instanceof ViewGroup) {
                return (ViewGroup) view;
            }
            if (MULTITASK_PANEL.equals(name)) {
                insidePanel = true;
            }
            if (insidePanel && fallback == null && name.contains("MultiTaskRecyclerView")
                    && view instanceof ViewGroup) {
                fallback = (ViewGroup) view;
            }
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) {
                    View child = group.getChildAt(i);
                    if (child != null) {
                        queue.addLast(child);
                    }
                }
            }
        }
        return fallback;
    }

    private static boolean hasCardFrame(View root) {
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(root);
        for (int visited = 0; !queue.isEmpty() && visited < 128; visited++) {
            View view = queue.removeFirst();
            if (isCardFrame(view)) {
                return true;
            }
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) {
                    View child = group.getChildAt(i);
                    if (child != null) {
                        queue.addLast(child);
                    }
                }
            }
        }
        return false;
    }

    private static boolean isCardFrame(View view) {
        String name = view.getClass().getName();
        return MULTITASK_CARD_FRAME.equals(name) || name.endsWith(".MinusScreenRoundFrameLayout");
    }

    private static Item extractItem(View itemRoot, int index) {
        List<String> texts = new ArrayList<>();
        ImageView preferredIcon = null;
        ImageView fallbackIcon = null;
        View clickableTarget = (itemRoot.isClickable() || itemRoot.hasOnClickListeners()) ? itemRoot : null;
        View frameClickable = null;

        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(itemRoot);
        for (int visited = 0; !queue.isEmpty() && visited < 160; visited++) {
            View view = queue.removeFirst();
            if (isCardFrame(view)) {
                if (frameClickable == null) {
                    frameClickable = findClickableInSubtree(view);
                }
                // 跳过缩略图内部视图，避免误读预览角标文字或截图 ImageView
                continue;
            }
            if (clickableTarget == null && view != itemRoot
                    && (view.isClickable() || view.hasOnClickListeners())
                    && !view.getClass().getName().endsWith("WeImageView")) {
                clickableTarget = view;
            }
            if (view.getVisibility() == View.VISIBLE) {
                if (view instanceof TextView) {
                    CharSequence raw = ((TextView) view).getText();
                    String trimmed = raw == null ? "" : raw.toString().trim();
                    if (!trimmed.isEmpty()) {
                        texts.add(trimmed);
                    }
                } else if (view instanceof ImageView) {
                    Drawable drawable = ((ImageView) view).getDrawable();
                    if (drawable != null) {
                        if (!view.getClass().getName().endsWith("WeImageView")) {
                            if (preferredIcon == null) {
                                preferredIcon = (ImageView) view;
                            }
                        } else if (!view.isClickable() && !view.hasOnClickListeners()
                                && fallbackIcon == null) {
                            fallbackIcon = (ImageView) view;
                        }
                    }
                }
            }
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) {
                    View child = group.getChildAt(i);
                    if (child != null) {
                        queue.addLast(child);
                    }
                }
            }
        }

        String title;
        String subtitle = "";
        if (texts.isEmpty()) {
            title = "浮窗 " + (index + 1);
        } else if (texts.size() == 1) {
            title = texts.get(0);
        } else {
            title = texts.get(texts.size() - 1);
            subtitle = texts.get(0);
        }

        ImageView chosenIcon = preferredIcon != null ? preferredIcon : fallbackIcon;
        Bitmap icon = chosenIcon == null ? null : captureIconBitmap(chosenIcon);
        View target = clickableTarget != null ? clickableTarget
                : frameClickable != null ? frameClickable : itemRoot;
        return new Item(index, title, subtitle, icon, target);
    }

    private static View findClickableInSubtree(View root) {
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(root);
        for (int visited = 0; !queue.isEmpty() && visited < 48; visited++) {
            View view = queue.removeFirst();
            if (view.isClickable() || view.hasOnClickListeners()) {
                return view;
            }
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) {
                    View child = group.getChildAt(i);
                    if (child != null) {
                        queue.addLast(child);
                    }
                }
            }
        }
        return null;
    }

    private static Bitmap captureIconBitmap(ImageView imageView) {
        try {
            Drawable drawable = imageView.getDrawable();
            if (drawable == null) {
                return null;
            }
            if (drawable instanceof BitmapDrawable) {
                Bitmap bitmap = ((BitmapDrawable) drawable).getBitmap();
                if (bitmap != null && !bitmap.isRecycled()) {
                    return bitmap;
                }
            }
            float density = imageView.getResources().getDisplayMetrics().density;
            int size = Math.max(24, Math.min(96, Math.round(density * 24f)));
            Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Rect original = new Rect(drawable.getBounds());
            try {
                drawable.setBounds(0, 0, size, size);
                drawable.draw(new Canvas(bitmap));
            } finally {
                drawable.setBounds(original);
            }
            return bitmap;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void toast(final Activity activity, final String message) {
        try {
            ImagePicker.INSTANCE.toast(activity, message);
        } catch (Throwable ignored) {
        }
    }

    private static void log(String message) {
        try {
            XposedBridge.log(TAG + message);
        } catch (Throwable ignored) {
        }
    }
}
