package dev.weliquid.feature;

import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.AbsListView;
import android.widget.ImageView;

import java.util.WeakHashMap;

/** Negative Z keeps wallpaper behind the host without shifting native child indices. */
final class WallpaperUnderlay extends ImageView implements View.OnAttachStateChangeListener,
        ViewTreeObserver.OnPreDrawListener {
    private static final int NATIVE_TABS = 0x7f093c64;
    private static final int LOADING_PANEL = 0x7f094168;
    private static final int PAGE_FILL = 0x7f0953fe;
    private static final int CONVERSATION_EMPTY_FOOTER = 2131300414;
    private static final WeakHashMap<WallpaperUnderlay, Boolean> active = new WeakHashMap<>();

    static WallpaperUnderlay find(View host) {
        WallpaperUnderlay global = null;
        View root = host.getRootView();
        for (WallpaperUnderlay image : active.keySet()) {
            if (image.getRootView() != root || !image.isShown() || image.getDrawable() == null) continue;
            if (HomeWallpaperFeature.OVERLAY_TAG.equals(image.getTag())) {
                // VAS slides the home branch left, while its sibling stays at the window origin.
                // Only descendants of the home branch can sample that translated image.
                for (View view = host; view != null; view = view.getParent() instanceof View parent ? parent : null) {
                    if (view == image.getParent()) return image;
                }
                continue;
            }
            global = image;
        }
        return global;
    }

    private static final WeakHashMap<View, Fill> fills = new WeakHashMap<>();

    // A card taking over a cleared header must not save the temporary transparent
    // fill as WeChat's background when the wallpaper is later disabled.
    static Drawable originalBackground(View view) {
        Fill fill = fills.get(view);
        return fill != null && fill.applied(view) ? fill.original : view.getBackground();
    }

    private final WeakHashMap<View, Boolean> owned = new WeakHashMap<>();
    private ViewTreeObserver tree;
    private boolean pass;
    private java.lang.ref.WeakReference<View> conversationList, homePager;
    private Drawable lastPicture;
    private int lastAlpha, lastWidth, lastHeight;
    private boolean pictureChanged;
    private int startupFrames;
    private boolean homeReady;
    private final WeakHashMap<View, Integer> loadingPasses = new WeakHashMap<>();
    private boolean settlingPage;
    private final WeakHashMap<View, int[]> offsets = new WeakHashMap<>();
    private final int[] imageAt = new int[2], listAt = new int[2];
    private final android.graphics.Rect visible = new android.graphics.Rect();

    boolean homeListVisible() {
        View pager = homePager == null ? null : homePager.get();
        if (pager != null && pager.isShown() && pager.getGlobalVisibleRect(visible)) return true;
        View list = conversationList == null ? null : conversationList.get();
        return list != null && list.isShown() && list.getGlobalVisibleRect(visible);
    }

    private static final class Fill {
        final Drawable original, clear;
        int owners;

        Fill(Drawable original, Drawable clear) {
            this.original = original;
            this.clear = clear;
        }

        boolean applied(View view) {
            return view.getBackground() == clear && (!(clear instanceof ColorDrawable color) || color.getColor() == 0);
        }
    }

    WallpaperUnderlay(Context context) {
        super(context);
        setBackground(new ColorDrawable(SettingsTheme.isDark(context) ? 0xff191919 : 0xffededed));
        addOnAttachStateChangeListener(this);
    }

    @Override public void onViewAttachedToWindow(View view) {
        active.put(this, true);
        tree = getViewTreeObserver();
        tree.addOnPreDrawListener(this);
        onPreDraw();
    }

    @Override public void onViewDetachedFromWindow(View view) {
        if (tree != null && tree.isAlive()) tree.removeOnPreDrawListener(this);
        active.remove(this);
        tree = null;
        restoreUnused(true);
    }

    @Override public void setVisibility(int visibility) {
        if (visibility == getVisibility()) return;
        super.setVisibility(visibility);
        if (tree != null) onPreDraw();
    }

    // Scrolling rebinds list children without necessarily dispatching a global layout.
    @Override public boolean onPreDraw() {
        pass = !pass;
        settlingPage = false;
        pictureChanged = lastPicture != getDrawable() || lastAlpha != getImageAlpha()
                || lastWidth != getWidth() || lastHeight != getHeight();
        lastPicture = getDrawable();
        lastAlpha = getImageAlpha();
        lastWidth = getWidth();
        lastHeight = getHeight();
        if (getVisibility() == VISIBLE && getParent() instanceof ViewGroup host) {
            getLocationInWindow(imageAt);
            for (int i = 0; i < host.getChildCount(); i++) visit(host.getChildAt(i));
        }
        restoreUnused(false);
        // On cold launch the native tab strip may draw before posted resume work
        // attaches the floating controls. Allow up to three layout passes to settle.
        View pager = homePager == null ? null : homePager.get();
        if (!homeReady && pager != null && pager.isShown() && HomeWallpaperFeature.OVERLAY_TAG.equals(getTag())) {
            NavigationBarFeature.Config config = NavigationBarFeature.config();
            View nativeTabs = getRootView().findViewById(NATIVE_TABS);
            if (config.enabled && config.floating && nativeTabs != null && nativeTabs.isShown()
                    && startupFrames < 3) {
                startupFrames++;
                postInvalidateOnAnimation();
                return false;
            }
            homeReady = true;
        }
        if (settlingPage) postInvalidateOnAnimation();
        return !settlingPage;
    }

    private void visit(View view) {
        // WeChat 8.0.76 marks the loading panel GONE before its exit animation
        // finishes. Keep its fill clear while the parent still draws the fading child.
        if (view.getId() == LOADING_PANEL && view instanceof ViewGroup
                && view.getWidth() * 4 >= getWidth() * 3 && view.getHeight() * 2 >= getHeight()) {
            clearFill(view);
            // The first aligned frame can still contain the placeholder adapter.
            // Give it a bounded chance to publish the real rows before drawing.
            if (homePager != null && homePager.get() != null && view.isShown()) {
                view.getLocationInWindow(listAt);
                if (listAt[0] == imageAt[0]) {
                    int count = loadingPasses.getOrDefault(view, 0);
                    if (count < 2) {
                        loadingPasses.put(view, count + 1);
                        settlingPage = true;
                    }
                }
            }
            return;
        }
        if (view.getVisibility() != VISIBLE) return;
        if (view.getId() == PAGE_FILL && view.getWidth() >= getWidth() && view.getHeight() * 2 >= getHeight()) {
            clearFill(view);
            return;
        }
        if (!(view instanceof ViewGroup group)) return;
        String name = view.getClass().getName();
        if (name.endsWith("ChattingUILayout") && HomeWallpaperFeature.OVERLAY_TAG.equals(getTag())) return;
        boolean list = group instanceof AbsListView || name.endsWith("RecyclerView")
                || name.endsWith("ScrollView") || name.endsWith("ListView");
        if (group.getWidth() * 4 < getWidth() * 3) return;
        if (!list && group.getHeight() * 2 < getHeight()) return;
        if ((name.equals("com.tencent.mm.ui.mogic.WxViewPager") || name.equals("com.tencent.mm.ui.base.CustomViewPager"))
                && (homePager == null || homePager.get() != group)) {
            homePager = new java.lang.ref.WeakReference<>(group);
        }
        boolean conversations = name.endsWith("ConversationListView");
        if (name.equals("com.tencent.mm.ui.conversation.ConversationListView")
                && (conversationList == null || conversationList.get() != group))
            conversationList = new java.lang.ref.WeakReference<>(group);
        clearFill(group, conversations);
        if (list) {
            // Lists that draw their own copy of the image cache it in their display list.
            int[] offset = offsets.get(group);
            group.getLocationInWindow(listAt);
            int x = listAt[0] - imageAt[0], y = listAt[1] - imageAt[1];
            if (pictureChanged || offset == null || offset[0] != x || offset[1] != y) {
                if (offset == null) offsets.put(group, offset = new int[2]);
                offset[0] = x;
                offset[1] = y;
                group.invalidate();
            }
            // The group-tab header manages its own opaque backing during a mini-program pull.
            int firstRow = conversations && group instanceof android.widget.ListView rows
                    ? Math.max(0, rows.getHeaderViewsCount() - rows.getFirstVisiblePosition()) : 0;
            for (int i = 0; i < Math.min(firstRow, group.getChildCount()); i++) {
                View header = group.getChildAt(i);
                if (header instanceof ViewGroup container && container.getChildCount() > 0)
                    clearHeader(container, 0);
            }
            for (int i = firstRow; i < group.getChildCount(); i++) {
                View row = group.getChildAt(i);
                if (row.getVisibility() != VISIBLE) continue;
                // WeChat stretches its empty footer to fill short/filtered groups.
                // Unlike a conversation card, the footer owns an opaque root fill.
                if (conversations && row.getId() == CONVERSATION_EMPTY_FOOTER) {
                    clearFill(row);
                    continue;
                }
                if (!(row instanceof ViewGroup) || row.getWidth() * 10 < group.getWidth() * 9) continue;
                if (conversations) clearConversationRow(row, row.getWidth(), row.getHeight(), 0);
                else clearFill(row);
            }
            return;
        }
        for (int i = 0; i < group.getChildCount(); i++) visit(group.getChildAt(i));
    }

    // Device-login tips sit in a ListView header with several full-width nested fills.
    private void clearHeader(ViewGroup group, int depth) {
        if (group.getWidth() * 4 < getWidth() * 3 || group.getVisibility() != VISIBLE) return;
        // The taskbar owns the mini-program search box, including its contrast fill.
        if (group.getClass().getName().equals("com.tencent.mm.plugin.taskbar.ui.TaskBarContainer")) return;
        clearFill(group, true);
        if (depth >= 7) return;
        for (int i = 0; i < group.getChildCount(); i++) {
            if (group.getChildAt(i) instanceof ViewGroup child) clearHeader(child, depth + 1);
        }
    }

    // Only descend through row-sized containers. Keep icons, unread badges and text opaque.
    private void clearConversationRow(View row, int width, int height, int depth) {
        if (!(row instanceof ViewGroup group) || row.getWidth() * 5 < width * 4
                || row.getHeight() * 4 < height * 3 || row.getVisibility() != VISIBLE) return;
        // FeedCards owns the row itself, including its pressed and pinned states.
        if (depth > 0) clearFill(row, true);
        if (depth < 6) {
            for (int i = 0; i < group.getChildCount(); i++)
                clearConversationRow(group.getChildAt(i), width, height, depth + 1);
        }
    }

    private void clearFill(View view) { clearFill(view, false); }

    private void clearFill(View view, boolean conversation) {
        Drawable original = view.getBackground();
        if (original == null) return;
        Fill fill = fills.get(view);
        if (fill == null || !fill.applied(view)) {
            Drawable replacement = replacement(original, conversation);
            if (replacement == null) return;
            Fill next = new Fill(original, replacement);
            if (fill != null) next.owners = fill.owners;
            fills.put(view, next);
            view.setBackground(next.clear);
            fill = next;
        }
        if (owned.put(view, pass) == null) fill.owners++;
    }

    private static Drawable replacement(Drawable original, boolean conversation) {
        if (original instanceof ColorDrawable color) {
            int argb = color.getColor();
            int r = (argb >> 16) & 255, g = (argb >> 8) & 255, b = argb & 255;
            if ((argb >>> 24) != 255 || Math.max(r, Math.max(g,b)) - Math.min(r, Math.min(g,b)) > 10
                    || (r > 50 && r < 220)) return null;
            return new ColorDrawable(0);
        }
        // A selector can reset its alpha when WeChat switches drawable state.
        if (conversation && (original.isStateful() || original instanceof android.graphics.drawable.GradientDrawable)) {
            return new ColorDrawable(0);
        }
        return null;
    }

    private void restoreUnused(boolean all) {
        var iterator = owned.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            if (!all && entry.getValue() == pass) continue;
            View view = entry.getKey();
            iterator.remove();
            Fill fill = fills.get(view);
            if (fill != null && --fill.owners == 0) {
                fills.remove(view);
                if (fill.applied(view)) view.setBackground(fill.original);
            }
        }
    }
}
