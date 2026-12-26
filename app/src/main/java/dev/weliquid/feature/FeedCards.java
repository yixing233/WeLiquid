package dev.weliquid.feature;

import android.graphics.Canvas;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.ListView;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.WeakHashMap;

import dev.weliquid.WexStore;
import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedBridge;

/** Backgrounds only. Keep native list positions, clicks, swipe actions and media children. */
final class FeedCards implements ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
    private static final String CONVERSATIONS = "com.tencent.mm.ui.conversation.ConversationListView";
    private static final WeakHashMap<ViewGroup, WeakReference<FeedCards>> lists = new WeakHashMap<>();
    private static final int[] hostAt = new int[2], imageAt = new int[2];
    private static final WeakHashMap<View, Boolean> pinnedRows = new WeakHashMap<>();
    private static boolean chats, posts, devices, folds, miniSearch;
    private static int chatRadius, postRadius, revision;
    private final ViewGroup list;
    private final boolean timeline;
    private final ArrayList<Row> rows = new ArrayList<>();
    private final ConversationDividerGuard divider = new ConversationDividerGuard();
    private ViewTreeObserver tree;
    private Drawable savedBase, base;
    private View previousWallpaper;
    private int applied = -1;
    private boolean dark;
    private View taskBottom, searchBox;
    private float bottomAlpha;
    private Drawable originalSearch;
    private WallpaperGlass searchFill;
    private final ArrayList<MessageMenuCard.Saved> searchInk = new ArrayList<>();
    private Row device;

    private void styleTaskBar(View header) {
        View bottom = header == null ? null : header.findViewById(0x7f090470);
        if (bottom != null && !bottom.getClass().getName().endsWith(".TaskBarBottomView")) bottom = null;
        if (taskBottom != bottom) {
            if (taskBottom != null && taskBottom.getAlpha() == 0f) taskBottom.setAlpha(bottomAlpha);
            taskBottom = bottom;
        }
        if (bottom != null && bottom.getAlpha() != 0f) {
            bottomAlpha = bottom.getAlpha();
            bottom.setAlpha(0f);
        }
        View label = !miniSearch || header == null ? null : header.findViewById(0x7f090476);
        View box = label != null && label.getParent() instanceof android.widget.LinearLayout parent ? parent : null;
        if (searchBox != box || box != null && box.getBackground() != searchFill) {
            if (searchFill != null) searchFill.release();
            searchFill = null;
            for (MessageMenuCard.Saved state : searchInk) state.restore();
            searchInk.clear();
            if (searchBox != null && searchBox.getBackground() == searchFill) searchBox.setBackground(originalSearch);
            searchBox = box;
            originalSearch = null;
        }
        if (box != null && (searchFill == null || box.getBackground() != searchFill)) {
            originalSearch = box.getBackground();
            searchFill = new WallpaperGlass(box, "page_cards", 16 * box.getResources().getDisplayMetrics().density, dark).liquid();
            box.setBackground(searchFill);
            ViewGroup group = (ViewGroup) box;
            for (int i = 0; i < group.getChildCount(); i++) {
                MessageMenuCard.Saved state = new MessageMenuCard.Saved(group.getChildAt(i));
                state.tint(dark ? 0xfff4f6fa : 0xff263644);
                searchInk.add(state);
            }
        }
    }

    static void init(ClassLoader loader) throws ReflectiveOperationException {
        refresh();
        ConversationListBridge.addListener((adapter, row, conversation, position, count, previous, next) -> {
            pinnedRows.put(row, ConversationGroupingFeature.pinned(conversation));
        });
        Class<?> type = Class.forName(CONVERSATIONS, false, loader);
        for (var constructor : type.getDeclaredConstructors()) {
            XposedBridge.hookMethod(constructor, new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    if (!param.hasThrowable() && param.thisObject instanceof ListView view) watch(view, false);
                }
            });
        }
        // Paint after WeChat's transition wash and before any native header or row is drawn.
        Method draw = type.getDeclaredMethod("onDraw", Canvas.class);
        XposedBridge.hookMethod(draw, new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                if (param.hasThrowable() || !(param.thisObject instanceof ListView view)) return;
                View image = wallpaper(view);
                if (image != null) drawWallpaper((Canvas) param.args[0], view, image, false);
            }
        });
    }

    static View wallpaper(View host) { return WallpaperUnderlay.find(host); }

    static void drawWallpaper(Canvas canvas, View host, View image, boolean toolbar) {
        host.getLocationInWindow(hostAt);
        image.getLocationInWindow(imageAt);
        int save = canvas.save();
        try {
            int top = toolbar ? Math.max(imageAt[1] - hostAt[1],
                    -Math.round(48 * host.getResources().getDisplayMetrics().density)) : 0;
            canvas.clipRect(0, top, host.getWidth(), host.getHeight());
            canvas.translate(imageAt[0] - hostAt[0], imageAt[1] - hostAt[1]);
            image.draw(canvas);
        } finally { canvas.restoreToCount(save); }
    }

    static void refresh() {
        chats = WexStore.INSTANCE.getBool("conversation_cards_enabled", false);
        devices = WexStore.INSTANCE.getBool("device_card_enabled", false);
        folds = WexStore.INSTANCE.getBool("fold_card_enabled", false);
        miniSearch = WexStore.INSTANCE.getBool("mini_search_enabled", false);
        posts = WexStore.INSTANCE.getBool("moments_cards_enabled", true);
        chatRadius = BubbleSettings.readInt("conversation_cards_corner_dp", 16, 0, 40);
        postRadius = BubbleSettings.readInt("moments_cards_corner_dp", 18, 0, 40);
        revision++;
        for (ViewGroup list : lists.keySet()) list.postInvalidate();
    }

    static void watch(ViewGroup list, boolean timeline) {
        WeakReference<FeedCards> ref = lists.get(list);
        if (ref != null && ref.get() != null) return;
        FeedCards session = new FeedCards(list, timeline);
        lists.put(list, new WeakReference<>(session));
        list.addOnAttachStateChangeListener(session);
        if (list.isAttachedToWindow()) session.onViewAttachedToWindow(list);
    }

    private FeedCards(ViewGroup list, boolean timeline) {
        this.list = list;
        this.timeline = timeline;
    }

    @Override public void onViewAttachedToWindow(View view) {
        tree = list.getViewTreeObserver();
        tree.addOnPreDrawListener(this);
    }

    @Override public void onViewDetachedFromWindow(View view) {
        if (tree != null && tree.isAlive()) tree.removeOnPreDrawListener(this);
        tree = null;
        clear();
    }

    private void styleDevice(int count, View image) {
        ViewGroup target = null;
        for (int i = 0; i < count && i < list.getChildCount(); i++) {
            if (!(list.getChildAt(i) instanceof ViewGroup header) || header.getHeight() <= 0
                    || header.getHeight() > 96 * list.getResources().getDisplayMetrics().density || !header.isShown()) continue;
            View panel = header.findViewById(0x7f0907eb);
            if (panel != null && panel.isShown() && panel.findViewById(0x7f0907ee) instanceof android.widget.TextView
                    && panel.findViewById(0x7f0907e7) != null) {
                target = header;
                break;
            }
        }
        if (device != null && (device.view != target || device.view.getBackground() != device.surface)) {
            device.restore();
            device = null;
        }
        if (device == null && target != null) device = new Row(target, image, true);
        if (device != null) device.press(target.isPressed());
    }

    private void clear() {
        styleDevice(0, null);
        styleTaskBar(null);
        for (Row row : rows) row.restore();
        rows.clear();
        divider.restore();
        if (base != null && list.getBackground() == base) list.setBackground(savedBase);
        base = savedBase = null;
        previousWallpaper = null;
        applied = -1;
    }

    @Override public boolean onPreDraw() {
        View image = wallpaper(list);
        if ((timeline ? !posts : !chats && !devices && !folds && image == null) || !list.isShown()) {
            if (applied >= 0) clear();
            return true;
        }
        boolean night = SettingsTheme.isDark(list.getContext());
        if (applied != revision || image != previousWallpaper || dark != night) {
            clear();
            dark = night;
            applied = revision;
            previousWallpaper = image;
            if (timeline && image == null) {
                savedBase = list.getBackground();
                base = new ColorDrawable(dark ? 0xff101114 : 0xffeff1f6);
                list.setBackground(base);
            }
        }
        int first = 0, end = list.getChildCount();
        if (list instanceof ListView nativeList) {
            first = Math.max(0, nativeList.getHeaderViewsCount() - nativeList.getFirstVisiblePosition());
            end = Math.min(end, nativeList.getCount() - nativeList.getFooterViewsCount() - nativeList.getFirstVisiblePosition());
            if (!timeline) {
                divider.hide(nativeList);
                if (devices) styleDevice(first, image);
                View header = image != null && first > 0 ? list.getChildAt(0) : null;
                styleTaskBar(header != null && header.getClass().getName().equals("com.tencent.mm.plugin.taskbar.ui.TaskBarContainer")
                        ? header : null);
            }
        }
        View fold = null;
        if (!timeline && folds) {
            float dp = list.getResources().getDisplayMetrics().density;
            for (int i = 0; i < list.getChildCount(); i++) {
                View item = list.getChildAt(i);
                if (item.getHeight() > 22 * dp && item.getHeight() < 64 * dp && item.isShown()
                        && foldLabel(item, 0)) { fold = item; break; }
            }
        }
        for (int i = rows.size() - 1; i >= 0; i--) {
            Row row = rows.get(i);
            int index = list.indexOfChild(row.view);
            if (row.special != (row.view == fold) || !row.special && (index < first || index >= end) || row.view.getBackground() != row.surface
                    || !row.special && row.pinned != pinned(row.view)) {
                row.restore();
                rows.remove(i);
            }
        }
        for (int i = fold == null ? first : 0; i < (fold == null ? end : list.getChildCount()); i++) {
            View child = list.getChildAt(i);
            if (child != fold && (i < first || i >= end || !timeline && !chats && image == null)) continue;
            if (!(child instanceof ViewGroup group) || child.getVisibility() != View.VISIBLE
                    || child.getWidth() < list.getWidth() * .8f || child != fold && child.getHeight() < 44 * child.getResources().getDisplayMetrics().density) continue;
            if (timeline && child.findViewById(0x7f0902d1) == null && child.findViewById(0x7f0902e7) == null && child.findViewById(0x7f0902e9) == null
                    && child.findViewById(0x7f09031c) == null) continue;
            Row styled = null;
            for (Row row : rows) if (row.view == child) { styled = row; break; }
            if (styled == null) {
                styled = new Row(group, image, child == fold);
                rows.add(styled);
            }
            if (timeline) styled.styleComments();
            else if (chats) styled.press(child.isPressed());
        }
        return true;
    }

    private static boolean foldLabel(View v, int depth) {
        if (v.getVisibility() != View.VISIBLE) return false;
        if (v instanceof android.widget.TextView text) {
            CharSequence name = text.getText();
            return "折叠置顶聊天".contentEquals(name) || "展开置顶聊天".contentEquals(name);
        }
        if (depth < 5 && v instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++) if (foldLabel(group.getChildAt(i), depth + 1)) return true;
        return false;
    }

    private boolean pinned(View row) {
        return !timeline && chats && Boolean.TRUE.equals(pinnedRows.get(row));
    }

    private final class Row {
        final boolean pinned, special;
        final ViewGroup view;
        final ArrayList<MessageMenuCard.Saved> saved = new ArrayList<>();
        final Drawable surface;
        WallpaperGlass glass;
        ViewGroup comments;
        int commentCount = -1;
        final ArrayList<MessageMenuCard.Saved> commentStates = new ArrayList<>();

        Row(ViewGroup view, View image, boolean special) {
            this.special = special;
            this.view = view;
            float density = view.getResources().getDisplayMetrics().density;
            int side = Math.round((timeline ? 8 : 7) * density), gap = Math.round((timeline ? 5 : 3) * density);
            float radius = (timeline ? postRadius : chatRadius) * density;
            String key = timeline ? "moments_cards" : "conversation_cards";
            int mode = ChatGlassSurface.mode(key);
            pinned = !special && pinned(view);
            int accent = dark ? 0x30ffffff : 0x24000000;
            int color = dark ? 0xff232426 : 0xffffffff;
            if (!timeline && image != null) color = 0;
            if (!timeline && !chats && !special) {
                android.graphics.drawable.StateListDrawable selector = new android.graphics.drawable.StateListDrawable();
                selector.addState(new int[]{android.R.attr.state_pressed}, new ColorDrawable(accent));
                selector.addState(new int[0], new ColorDrawable(color));
                surface = selector;
            } else if (image != null && (special || mode != ChatGlassSurface.PLAIN)) {
                glass = new WallpaperGlass(view, key, radius, dark);
                if (special) glass.liquid();
                surface = card(glass, side, gap, density);
            } else {
                GradientDrawable panel = new GradientDrawable();
                panel.setColor(color);
                panel.setCornerRadius(radius);
                panel.setStroke(Math.max(1, Math.round(density * .5f)), dark ? 0x24ffffff : 0x12000000);
                surface = card(panel, side, gap, density);
            }
            replace(view, surface);
            // With wallpaper, the underlay tracks nested fills across adapter rebinds.
            if (timeline || image == null || special) clearPanels(view, 0);
        }

        private Drawable card(Drawable material, int side, int gap, float density) {
            if (timeline) return new InsetDrawable(material, side, gap, side, gap);
            return new InsetDrawable(material, side, gap, side, gap) {
                final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                final android.graphics.Path pin = pinned ? pinOutline() : null;
                final android.graphics.Matrix shift = new android.graphics.Matrix();
                android.graphics.LinearGradient sheen;

                @Override public void draw(Canvas canvas) {
                    super.draw(canvas);
                    android.graphics.Rect bounds = material.getBounds();
                    if (progress > 0f && !bounds.isEmpty()) {
                        float span = bounds.width() * .68f;
                        if (sheen == null) sheen = new android.graphics.LinearGradient(0, 0, span, span * .32f,
                                new int[]{0x00adfaff, 0x35b2efff, 0x88ffffff, 0x44e5e2ff, 0x00b4fff7},
                                null, android.graphics.Shader.TileMode.CLAMP);
                        shift.setTranslate(bounds.left - span * 1.1f + sweep * (bounds.width() + span * 1.5f), bounds.top);
                        float radius = chatRadius * density;
                        paint.setStyle(android.graphics.Paint.Style.FILL);
                        paint.setColor((Math.round(36 * progress) << 24) | 0xffffff);
                        canvas.drawRoundRect(bounds.left, bounds.top, bounds.right, bounds.bottom, radius, radius, paint);
                        sheen.setLocalMatrix(shift);
                        paint.setShader(sheen);
                        paint.setAlpha(Math.round(255 * Math.min(1f, progress * 2)));
                        canvas.drawRoundRect(bounds.left, bounds.top, bounds.right, bounds.bottom, radius, radius, paint);
                        paint.setShader(null);
                    }
                    if (pin == null) return;
                    int save = canvas.save();
                    canvas.translate(bounds.right - 12 * density, bounds.bottom - 7 * density);
                    canvas.scale(.77f * density, .77f * density);
                    canvas.rotate(35);
                    paint.setStyle(android.graphics.Paint.Style.STROKE);
                    paint.setStrokeJoin(android.graphics.Paint.Join.ROUND);
                    paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
                    paint.setStrokeWidth(2.5f);
                    paint.setColor(dark ? 0x66000000 : 0x99ffffff);
                    canvas.drawPath(pin, paint);
                    paint.setStrokeWidth(1.45f);
                    paint.setColor(dark ? 0xffeeeeee : 0xff485465);
                    canvas.drawPath(pin, paint);
                    canvas.restoreToCount(save);
                }
            };
        }

        private android.graphics.Path pinOutline() {
            android.graphics.Path pin = new android.graphics.Path();
            pin.moveTo(-4, -7); pin.lineTo(4, -7); pin.lineTo(4, -5);
            pin.lineTo(3, -5); pin.lineTo(3, 0); pin.lineTo(5, 2); pin.lineTo(5, 3);
            pin.lineTo(-5, 3); pin.lineTo(-5, 2); pin.lineTo(-3, 0);
            pin.lineTo(-3, -5); pin.lineTo(-4, -5); pin.close();
            pin.moveTo(0, 3); pin.lineTo(0, 8);
            return pin;
        }

        private android.animation.ValueAnimator motion;
        private android.animation.ValueAnimator shimmer;
        private float sweep;
        private boolean pressed;
        private float progress, originalX, originalY;

        // Observe ListView's native press state without taking over its gestures or animator.
        void press(boolean down) {
            if (pressed == down) return;
            pressed = down;
            if (motion != null) motion.cancel();
            if (down && progress == 0f) {
                originalX = view.getScaleX();
                originalY = view.getScaleY();
            }
            if (shimmer != null) shimmer.cancel();
            if (down && android.animation.ValueAnimator.areAnimatorsEnabled()) {
                shimmer = android.animation.ValueAnimator.ofFloat(0f, 1f);
                shimmer.setDuration(480);
                shimmer.setRepeatCount(android.animation.ValueAnimator.INFINITE);
                shimmer.setInterpolator(new android.view.animation.LinearInterpolator());
                shimmer.addUpdateListener(frame -> {
                    sweep = (float) frame.getAnimatedValue();
                    surface.invalidateSelf();
                });
                shimmer.start();
            }
            motion = android.animation.ValueAnimator.ofFloat(progress, down ? 1f : 0f);
            motion.setDuration(down ? 135 : 325);
            motion.setInterpolator(down ? new android.view.animation.DecelerateInterpolator()
                    : new android.view.animation.OvershootInterpolator(1.5f));
            motion.addUpdateListener(anim -> {
                progress = (float) anim.getAnimatedValue();
                view.setScaleX(originalX * (1f - .052f * progress));
                view.setScaleY(originalY * (1f - .082f * progress));
                if (glass != null) glass.press(progress);
                else surface.invalidateSelf();
            });
            motion.start();
        }

        private void restoreComments() {
            for (MessageMenuCard.Saved state : commentStates) state.restore();
            commentStates.clear();
            comments = null;
            commentCount = -1;
        }

        private void styleComments() {
            // Improve and legacy timelines use different IDs for the likes/comment block.
            View block = view.findViewById(0x7f093890);
            if (block == null) block = view.findViewById(0x7f090328);
            if (!(block instanceof ViewGroup panel)) { restoreComments(); return; }
            ViewGroup replies = panel.findViewById(0x7f093892);
            if (replies == null) replies = panel.findViewById(0x7f0902f1);
            int count = replies == null ? 0 : replies.getChildCount();
            if (comments == panel && commentCount == count && (count == 0
                    || commentStates.get(1).view == replies.getChildAt(0))) return;
            restoreComments();
            comments = panel;
            commentCount = count;
            MessageMenuCard.Saved shell = new MessageMenuCard.Saved(panel);
            commentStates.add(shell);
            shell.setBackground(null);
            float density = view.getResources().getDisplayMetrics().density;
            int gap = Math.round(2 * density);
            for (int i = 0; i < count; i++) {
                View reply = replies.getChildAt(i);
                MessageMenuCard.Saved state = new MessageMenuCard.Saved(reply);
                commentStates.add(state);
                GradientDrawable tile = new GradientDrawable();
                tile.setCornerRadius(10 * density);
                tile.setColor(dark ? 0xff323236 : 0xfff3f4f6);
                state.setBackground(new InsetDrawable(tile, 0, gap, 0, gap));
            }
        }

        private void clearPanels(ViewGroup parent, int depth) {
            for (int i = 0; i < parent.getChildCount(); i++) {
                View child = parent.getChildAt(i);
                if (!(child instanceof ViewGroup group) || child.getWidth() < view.getWidth() * .8f
                        || child.getHeight() < view.getHeight() * .75f) continue;
                Drawable fill = child.getBackground();
                if (fill != null && (fill.isStateful() || fill instanceof ColorDrawable
                        || (special || timeline) && fill instanceof GradientDrawable)) replace(child, null);
                if (depth < 3) clearPanels(group, depth + 1);
            }
        }

        private void replace(View target, Drawable drawable) {
            MessageMenuCard.Saved state = new MessageMenuCard.Saved(target);
            saved.add(state);
            state.setBackground(drawable);
        }

        void restore() {
            if (shimmer != null) shimmer.cancel();
            if (motion != null) {
                motion.cancel();
                if (progress != 0f) {
                    view.setScaleX(originalX);
                    view.setScaleY(originalY);
                }
            }
            if (glass != null) glass.release();
            restoreComments();
            for (MessageMenuCard.Saved state : saved) state.restore();
        }
    }
}
