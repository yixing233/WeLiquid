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
    private static final int COMMENT_BLOCK = 0x7f093890;
    private static final int COMMENT_REPLIES = 0x7f093892;
    private static final int CHAT_LAYOUT = 0x7f090f4b;
    private static final int CARD_SIDE_DP = 7, CARD_GAP_DP = 3;
    private static final int TASK_BAR_BOTTOM = 0x7f090470;
    private static final int MINI_SEARCH_LABEL = 0x7f090476;
    private static final int DEVICE_LIST = 0x7f0941d7;
    private static final int FOLDED_HOST = 0x7f09451d;
    private static final int FOLDED_RULE = 0x7f0969e6;
    private static final int DEVICE_HEADER = 0x7f09193c;
    private static final int DEVICE_HEADER_CONTAINER = 0x7f09193a;
    private static final int DEVICE_DIVIDER = 0x7f091a0a;
    private static final int POST_CONTENT = 0x7f0902d1;
    private static final int POST_ACTIONS = 0x7f0902e7;
    private static final int POST_MENU = 0x7f0902e9;
    private static final int POST_LIKE = 0x7f09031c;
    private static final int ALT_COMMENT_BLOCK = 0x7f090328;
    private static final int ALT_COMMENT_REPLIES = 0x7f0902f1;
    private static final String CONVERSATIONS = "com.tencent.mm.ui.conversation.ConversationListView";
    private static final WeakHashMap<ViewGroup, WeakReference<FeedCards>> lists = new WeakHashMap<>();
    private static final int[] hostAt = new int[2], imageAt = new int[2];
    private static final WeakHashMap<View, Boolean> pinnedRows = new WeakHashMap<>();
    private static boolean chats, posts, devices, folds, miniSearch, commentCards, conversationMotion;
    private static int chatRadius, postRadius, profileLayout, revision;
    private final ViewGroup list;
    private final boolean timeline;
    private final java.util.IdentityHashMap<View, Row> rows = new java.util.IdentityHashMap<>();
    private int frame;
    private final boolean folded, deviceList;
    private Drawable nativeDivider;
    private int dividerHeight;
    private final ConversationDividerGuard divider = new ConversationDividerGuard();
    private ViewTreeObserver tree;
    private Drawable savedBase, base;
    private View previousWallpaper;
    private MomentsHeader compactHeader;
    private int applied = -1;
    private boolean dark;
    private View taskBottom, searchBox;
    private float bottomAlpha;
    private Drawable originalSearch;
    private WallpaperGlass searchFill;
    private final ArrayList<MessageMenuCard.Saved> searchInk = new ArrayList<>();
    private Row device;
    private View embeddedChat, chatImage;
    private View foldedToolbar;
    private int foldedOriginalTop, foldedWrittenTop = -1;
    private View decorBar;
    private float savedBarAlpha;

    // HyperOS keeps a separate navigationBarBackground above both sliding panes.
    private void exposeGestureArea(View root, boolean expose) {
        if (decorBar != null && (!expose || decorBar.getParent() != root)) {
            if (decorBar.getAlpha() == 0f) decorBar.setAlpha(savedBarAlpha);
            decorBar = null;
        }
        if (!expose || !(root instanceof ViewGroup group)) return;
        if (decorBar == null) {
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                View child = group.getChildAt(i);
                if (child.getId() != android.R.id.navigationBarBackground) continue;
                decorBar = child;
                savedBarAlpha = child.getAlpha();
                break;
            }
        }
        if (decorBar != null && decorBar.getAlpha() != 0f) {
            savedBarAlpha = decorBar.getAlpha();
            decorBar.setAlpha(0f);
        }
    }
    private final GestureStrip listStrip = new GestureStrip(), chatStrip = new GestureStrip();
    private final GestureStrip foldedStatus = new GestureStrip();
    private final ViewTreeObserver.OnGlobalLayoutListener findChat = this::locateChat;

    private void locateChat() {
        View root = list.getRootView();
        if (embeddedChat != null && embeddedChat.getRootView() == root && embeddedChat.isAttachedToWindow()
                && chatImage != null && chatImage.isAttachedToWindow()) return;
        View chat = root.findViewById(CHAT_LAYOUT);
        embeddedChat = chat != null && chat.getClass().getName().endsWith(".ChattingUILayout") ? chat : null;
        chatImage = embeddedChat == null ? null : backgroundIn(embeddedChat, 0);
    }

    private static View backgroundIn(View view, int depth) {
        String name = view.getClass().getName();
        if (name.endsWith(".ChattingImageBGView")) return view;
        if (depth > 10 || name.endsWith("RecyclerView") || view instanceof android.widget.AbsListView) return null;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            View result = backgroundIn(group.getChildAt(i), depth + 1);
            if (result != null) return result;
        }
        return null;
    }

    // The two pages slide independently. A decor overlay stays fixed even while
    // WeChat is animating its children with RenderNode transforms.
    private void syncGestureFill(View image) {
        View root = list.getRootView();
        android.view.WindowInsets insets = root.getRootWindowInsets();
        int height = insets == null || insets.isVisible(android.view.WindowInsets.Type.ime())
                || insets.getInsets(android.view.WindowInsets.Type.tappableElement()).bottom != 0
                ? 0 : insets.getInsetsIgnoringVisibility(android.view.WindowInsets.Type.navigationBars()).bottom;
        View page = folded && image != null && image.getParent() instanceof View parent ? parent : root;
        listStrip.update(page, image, height);
        if (folded) {
            chatStrip.update(embeddedChat, chatImage, height);
            exposeGestureArea(root, listStrip.page != null || chatStrip.page != null);
        }
    }

    static final class GestureStrip extends ColorDrawable {
        private View page, source;
        GestureStrip() { super(0); }

        void clear() {
            if (page != null) page.getOverlay().remove(this);
            page = source = null;
        }

        void update(View host, View image, int height) {
            update(host, image, height, false);
        }

        void updateChatGap(View layout) {
            android.view.WindowInsets insets = layout.getRootWindowInsets();
            int height = insets == null ? 0 : insets.getInsets(android.view.WindowInsets.Type.navigationBars()).bottom;
            if (height <= 0 || layout.getPaddingBottom() != height
                    || insets.isVisible(android.view.WindowInsets.Type.ime())
                    || insets.getInsets(android.view.WindowInsets.Type.tappableElement()).bottom > 0) {
                clear();
                return;
            }
            View image = layout == page && source != null && source.isAttachedToWindow()
                    ? source : backgroundIn(layout, 0);
            if (image == null || image.getHeight() + height != layout.getHeight()) {
                clear();
                return;
            }
            update(layout, image, height);
        }

        void update(View host, View image, int height, boolean top) {
            if (height <= 0 || host == null || image == null || !host.isAttachedToWindow()
                    || !image.isShown() || image.getWidth() < host.getWidth() || host.getHeight() <= height
                    || host.getHeight() != host.getRootView().getHeight()) {
                clear();
                return;
            }
            if (page != host || source != image) {
                clear();
                page = host;
                source = image;
                page.getOverlay().add(this);
            }
            if (top) setBounds(0, 0, host.getWidth(), height);
            else setBounds(0, host.getHeight() - height, host.getWidth(), host.getHeight());
        }

        @Override public void draw(Canvas canvas) {
            if (page == null || source == null) return;
            int save = canvas.save();
            try {
                canvas.clipRect(getBounds());
                source.getLocationInWindow(imageAt);
                page.getLocationInWindow(hostAt);
                int gap = hostAt[1] + page.getHeight() - imageAt[1] - source.getHeight();
                if (getBounds().top > 0 && gap > 0 && gap <= getBounds().height()) canvas.translate(0, gap);
                drawWallpaper(canvas, page, source, false);
            } finally { canvas.restoreToCount(save); }
        }
    }

    private void styleTaskBar(View header) {
        View bottom = header == null ? null : header.findViewById(TASK_BAR_BOTTOM);
        if (bottom != null && !bottom.getClass().getName().endsWith(".TaskBarBottomView")) bottom = null;
        if (taskBottom != bottom) {
            if (taskBottom != null && taskBottom.getAlpha() == 0f) taskBottom.setAlpha(bottomAlpha);
            taskBottom = bottom;
        }
        if (bottom != null && bottom.getAlpha() != 0f) {
            bottomAlpha = bottom.getAlpha();
            bottom.setAlpha(0f);
        }
        View label = !miniSearch || header == null ? null : header.findViewById(MINI_SEARCH_LABEL);
        View box = label != null && label.getParent() instanceof android.widget.LinearLayout parent ? parent : null;
        if (searchBox != box || box != null && box.getBackground() != searchFill) {
            if (searchFill != null) searchFill.release();
            for (MessageMenuCard.Saved state : searchInk) state.restore();
            searchInk.clear();
            if (searchBox != null && searchBox.getBackground() == searchFill) searchBox.setBackground(originalSearch);
            searchFill = null;
            searchBox = box;
            if (box != null) MiniSearchPage.registerEntry(box);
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
        ConversationOpenMotion.init(loader);
        ConversationReturnMotion.init(loader);
        MomentsCommentCards.init(loader);
        ConversationListBridge.addListener((adapter, row, conversation, position, count, previous, next) -> {
            pinnedRows.put(row, ConversationGroupingFeature.pinned(conversation));
        });
        XposedBridge.hookAllMethods(android.app.Activity.class, "onResume", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                if (!(param.thisObject instanceof android.app.Activity activity)) return;
                boolean devicePage = HomeWallpaperFeature.isDevices(activity);
                if (!devicePage && !HomeWallpaperFeature.isFolded(activity)) return;
                View decor = activity.getWindow().getDecorView();
                decor.post(() -> {
                    if (!decor.isAttachedToWindow()) return;
                    ViewGroup list = devicePage ? decor.findViewById(DEVICE_LIST) : foldedList(decor.findViewById(android.R.id.content));
                    if (list != null) watch(list, false);
                });
            }
        });
        XC_MethodHook observeTouch = new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                if (!(param.thisObject instanceof ListView list)
                        || (!chats && (!conversationMotion || list != ConversationListBridge.currentList()))) return;
                WeakReference<FeedCards> ref = lists.get(list);
                FeedCards session = ref == null ? null : ref.get();
                if (session != null && !session.timeline) session.touch(list, (android.view.MotionEvent) param.args[0]);
            }
        };
        XposedBridge.hookAllMethods(android.widget.AbsListView.class, "onInterceptTouchEvent", observeTouch);
        XposedBridge.hookAllMethods(android.widget.AbsListView.class, "onTouchEvent", observeTouch);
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
        conversationMotion = WexStore.INSTANCE.getBool("conversation_open_motion", true);
        chatRadius = BubbleSettings.readInt("conversation_cards_corner_dp", 16, 0, 40);
        ConversationReturnMotion.configure(conversationMotion, chats ? CARD_SIDE_DP : 0,
                chats ? CARD_GAP_DP : 0, chats ? chatRadius : 0);
        ConversationListBridge.observeClicks(conversationMotion ? row ->
                ConversationOpenMotion.prepare(row, CHAT_LAYOUT, chats ? CARD_SIDE_DP : 0,
                        chats ? CARD_GAP_DP : 0, chats ? chatRadius : 0,
                        ConversationReturnMotion.origin(row)) : null);
        devices = WexStore.INSTANCE.getBool("device_card_enabled", false);
        folds = WexStore.INSTANCE.getBool("fold_card_enabled", false);
        miniSearch = WexStore.INSTANCE.getBool("mini_search_enabled", false);
        posts = WexStore.INSTANCE.getBool("moments_cards_enabled", true);
        commentCards = WexStore.INSTANCE.getBool("moments_comment_cards_enabled", false);
        postRadius = BubbleSettings.readInt("moments_cards_corner_dp", 18, 0, 40);
        profileLayout = BubbleSettings.readInt(MomentsHeader.KEY, 0, 0, 3);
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
        android.app.Activity owner = timeline ? null : ChatToolbarLifecycle.findActivity(list.getContext());
        folded = HomeWallpaperFeature.isFolded(owner);
        deviceList = HomeWallpaperFeature.isDevices(owner);
    }

    @Override public void onViewAttachedToWindow(View view) {
        tree = list.getViewTreeObserver();
        if (folded) {
            locateChat();
            tree.addOnGlobalLayoutListener(findChat);
        }
        tree.addOnPreDrawListener(this);
    }

    @Override public void onViewDetachedFromWindow(View view) {
        if (folded) {
            restoreFoldedInset();
            foldedStatus.clear();
            foldedToolbar = null;
        }
        if (compactHeader != null) compactHeader.restore();
        compactHeader = null;
        if (folded && tree != null && tree.isAlive()) tree.removeOnGlobalLayoutListener(findChat);
        listStrip.clear();
        exposeGestureArea(null, false);
        chatStrip.clear();
        embeddedChat = null;
        chatImage = null;
        if (tree != null && tree.isAlive()) tree.removeOnPreDrawListener(this);
        tree = null;
        clear();
    }

    private void styleDevice(int count, View image) {
        ViewGroup body = DeviceLoginBanner.findContent(list, count);
        ViewGroup target = body == null ? null : (ViewGroup) body.getParent();
        if (device != null && device.view != target) {
            device.restore();
            device = null;
        }
        if (target == null) return;
        if (device == null) device = new Row(target, image, true, body);
        else device.banner.sync(body);
        device.press(list.hasWindowFocus() && (target.isPressed() || body.isPressed()));
    }

    private View touchRow, releasedRow;
    private float downX, downY;
    private int touchSlop, touchPosition;
    private long downTime;
    private boolean tracking, moved;

    // Observe the list's own events, including cancellation by a swipe or parent.
    private void touch(ListView host, android.view.MotionEvent event) {
        int action = event.getActionMasked();
        if (action == android.view.MotionEvent.ACTION_DOWN) {
            if (tracking && downTime == event.getDownTime()) return;
            finishTouch();
            releasedRow = null;
            downTime = event.getDownTime();
            downX = event.getX();
            downY = event.getY();
            int position = host.pointToPosition((int) downX, (int) downY);
            if (position < 0) return;
            touchRow = host.getChildAt(position - host.getFirstVisiblePosition());
            if (touchRow == null) return;
            touchPosition = position;
            tracking = true;
            moved = false;
            if (touchSlop == 0) touchSlop = android.view.ViewConfiguration.get(host.getContext()).getScaledTouchSlop();
            Row row = rows.get(touchRow);
            if (row != null) row.press(true);
            return;
        }
        if (!tracking) return;
        if (action == android.view.MotionEvent.ACTION_MOVE && !moved) {
            float dx = event.getX() - downX, dy = event.getY() - downY;
            if (dx * dx + dy * dy <= touchSlop * touchSlop) return;
            moved = true;
            Row row = rows.get(touchRow);
            if (row != null) row.press(false);
        } else if (action == android.view.MotionEvent.ACTION_UP) {
            // AbsListView can hold the pressed state before delivering onItemClick.
            // Start only the visual response here. The verified click still owns navigation.
            if (conversationMotion && !moved && host == ConversationListBridge.currentList()
                    && event.getEventTime() - downTime < android.view.ViewConfiguration.getLongPressTimeout()
                    && host.pointToPosition((int) event.getX(), (int) event.getY()) == touchPosition
                    && host.getChildAt(touchPosition - host.getFirstVisiblePosition()) == touchRow
                    && ConversationListBridge.rowIdentity(touchRow) != null) {
                ConversationOpenMotion.preview(touchRow, CHAT_LAYOUT, chats ? CARD_SIDE_DP : 0,
                        chats ? CARD_GAP_DP : 0, chats ? chatRadius : 0);
            }
            finishTouch();
        } else if (action == android.view.MotionEvent.ACTION_CANCEL
                || action == android.view.MotionEvent.ACTION_POINTER_DOWN) finishTouch();
    }

    private void finishTouch() {
        if (touchRow != null) {
            Row row = rows.get(touchRow);
            if (row != null) row.press(false);
        }
        releasedRow = touchRow;
        touchRow = null;
        tracking = false;
        moved = false;
    }

    private Row floatingFold;
    private ViewGroup foldHost;
    private int siblingCount = -1;

    private void styleFloatingFold(View image) {
        if (!(list.getParent() instanceof ViewGroup parent)) return;
        if (siblingCount != parent.getChildCount() || foldHost != null && foldHost.getParent() != parent) {
            siblingCount = parent.getChildCount();
            foldHost = null;
            for (int i = 0; i < siblingCount; i++) {
                View sibling = parent.getChildAt(i);
                if (sibling.getId() == FOLDED_HOST && sibling instanceof ViewGroup group) {
                    foldHost = group;
                    break;
                }
            }
        }
        ViewGroup target = foldHost != null && foldHost.isShown() && foldHost.getHeight() > 0 ? foldHost : null;
        if (floatingFold != null && (floatingFold.view != target || target.getBackground() != floatingFold.surface)) {
            floatingFold.restore();
            floatingFold = null;
        }
        if (target == null) return;
        if (floatingFold == null) {
            floatingFold = new Row(target, image, true);
            View rule = target.findViewById(FOLDED_RULE);
            if (rule != null) floatingFold.replace(rule, null);
        }
        floatingFold.press(target.isPressed());
    }

    private static ViewGroup foldedList(View view) {
        if (view instanceof ListView list) return list;
        if (view instanceof ViewGroup container && view.getClass().getName().endsWith("RecyclerView")) return container;
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                ViewGroup found = foldedList(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private void clear() {
        if (deviceList) listStrip.clear();
        finishTouch();
        releasedRow = null;
        if (floatingFold != null) floatingFold.restore();
        floatingFold = null;
        foldHost = null;
        siblingCount = -1;
        if (nativeDivider != null && list instanceof ListView nativeList && nativeList.getDivider() == null) {
            nativeList.setDivider(nativeDivider);
            nativeList.setDividerHeight(dividerHeight);
        }
        nativeDivider = null;
        styleDevice(0, null);
        styleTaskBar(null);
        for (Row row : rows.values()) row.restore();
        rows.clear();
        divider.restore();
        if (base != null && list.getBackground() == base) list.setBackground(savedBase);
        base = savedBase = null;
        previousWallpaper = null;
        applied = -1;
    }

    private void restoreFoldedInset() {
        if (foldedWrittenTop >= 0 && list.getPaddingTop() == foldedWrittenTop) {
            list.setPadding(list.getPaddingLeft(), foldedOriginalTop, list.getPaddingRight(), list.getPaddingBottom());
        }
        foldedWrittenTop = -1;
    }

    // The list and the embedded chat share a window. Recompute overlap from the
    // actual bar after the chat gives up edge-to-edge, never from the last added inset.
    private boolean syncFoldedHeader(boolean shown, View image) {
        View decor = list.getRootView();
        if (!shown || !chats || embeddedChat != null && embeddedChat.isShown() && embeddedChat.getAlpha() > 0
                && embeddedChat.getGlobalVisibleRect(chatBounds)) {
            foldedStatus.clear();
            if (!chats) restoreFoldedInset();
            return false;
        }
        android.view.WindowInsets insets = decor.getRootWindowInsets();
        int status = insets == null ? 0 : insets.getInsets(android.view.WindowInsets.Type.statusBars()).top;
        boolean transparent = image != null && (HomeWallpaperFeature.OVERLAY_TAG.equals(image.getTag())
                || GlobalBackgroundFeature.transparentStatusBar());
        foldedStatus.update(decor, image, transparent ? status : 0, true);
        if (transparent) {
            android.app.Activity owner = ChatToolbarLifecycle.findActivity(list.getContext());
            if (owner != null && owner.getWindow() != null && owner.getWindow().getStatusBarColor() != 0)
                owner.getWindow().setStatusBarColor(0);
        }
        if (foldedToolbar == null || !foldedToolbar.isAttachedToWindow() || !foldedToolbar.isShown()) {
            foldedToolbar = NativeTopBarCards.findTopBar(decor);
        }
        if (foldedToolbar == null || foldedToolbar.getHeight() == 0) return false;
        list.getLocationInWindow(hostAt);
        foldedToolbar.getLocationInWindow(imageAt);
        int overlap = imageAt[1] + foldedToolbar.getHeight() - hostAt[1];
        if (overlap > status + 120 * list.getResources().getDisplayMetrics().density) return false;
        int current = list.getPaddingTop();
        if (current != foldedWrittenTop) foldedOriginalTop = current;
        int target = Math.max(foldedOriginalTop, overlap);
        if (current == target) return false;
        foldedWrittenTop = target;
        list.setPadding(list.getPaddingLeft(), target, list.getPaddingRight(), list.getPaddingBottom());
        return true;
    }

    private final android.graphics.Rect chatBounds = new android.graphics.Rect();

    @Override public boolean onPreDraw() {
        boolean shown = list.isShown();
        View image = shown || folded ? wallpaper(list) : null;
        if (folded && syncFoldedHeader(shown, image)) return false;
        if (timeline && shown) {
            if (compactHeader == null) compactHeader = new MomentsHeader(list);
            if (compactHeader.update(image != null && !HomeWallpaperFeature.OVERLAY_TAG.equals(image.getTag()), profileLayout)) return false;
        }
        boolean enabled = deviceList ? devices : timeline ? posts : chats || !folded && (devices || folds || image != null);
        if (!shown || !enabled) {
            if (applied >= 0) clear();
            if (folded) syncGestureFill(image);
            return true;
        }
        boolean focused = list.hasWindowFocus();
        if (tracking && (!focused || list instanceof ListView host
                && host.getChildAt(touchPosition - host.getFirstVisiblePosition()) != touchRow)) finishTouch();
        boolean night = SettingsTheme.isDark(list.getContext());
        if (applied != revision || image != previousWallpaper || dark != night) {
            clear();
            dark = night;
            applied = revision;
            previousWallpaper = image;
            if ((timeline || folded && chats) && image == null) {
                savedBase = list.getBackground();
                base = new ColorDrawable(dark ? 0xff101114 : 0xffeff1f6);
                list.setBackground(base);
            }
        }
        if (folded || deviceList) syncGestureFill(image);
        int first = 0, end = list.getChildCount();
        if (list instanceof ListView nativeList) {
            first = Math.max(0, nativeList.getHeaderViewsCount() - nativeList.getFirstVisiblePosition());
            end = Math.min(end, nativeList.getCount() - nativeList.getFooterViewsCount() - nativeList.getFirstVisiblePosition());
            if (timeline && nativeList.getDivider() != null) {
                nativeDivider = nativeList.getDivider();
                dividerHeight = nativeList.getDividerHeight();
                nativeList.setDivider(null);
            }
            if (!timeline) {
                divider.hide(nativeList);
                if (folded && chats && nativeList.getDivider() != null) {
                    nativeDivider = nativeList.getDivider();
                    dividerHeight = nativeList.getDividerHeight();
                    nativeList.setDivider(null);
                }
                if (devices && !folded) styleDevice(first, image);
                View header = image != null && first > 0 ? list.getChildAt(0) : null;
                styleTaskBar(header != null && header.getClass().getName().equals("com.tencent.mm.plugin.taskbar.ui.TaskBarContainer")
                        ? header : null);
            }
        }
        View fold = null;
        if (!timeline && folds && !folded && !deviceList) {
            styleFloatingFold(image);
            float dp = list.getResources().getDisplayMetrics().density;
            for (int i = 0; i < list.getChildCount(); i++) {
                View item = list.getChildAt(i);
                if (item.getHeight() > 22 * dp && item.getHeight() < 64 * dp && item.isShown()
                        && foldLabel(item, 0)) { fold = item; break; }
            }
        }
        frame++;
        int visibleRows = 0;
        for (int i = fold == null ? first : 0; i < (fold == null ? end : list.getChildCount()); i++) {
            View child = list.getChildAt(i);
            View deviceHeader = null;
            if (deviceList) {
                deviceHeader = child.findViewById(DEVICE_HEADER);
                if (deviceHeader == null || !(deviceHeader.getParent() instanceof ViewGroup shell)) continue;
                child = shell;
            }
            boolean special = deviceList || child == fold;
            if (!special && (i < first || i >= end || !timeline && !chats && image == null)) continue;
            if (!(child instanceof ViewGroup group) || child.getVisibility() != View.VISIBLE
                    || child.getWidth() < list.getWidth() * .8f || child != fold && child.getHeight() < 44 * child.getResources().getDisplayMetrics().density) continue;
            if (timeline && child.findViewById(POST_CONTENT) == null && child.findViewById(POST_ACTIONS) == null && child.findViewById(POST_MENU) == null
                    && child.findViewById(POST_LIKE) == null) continue;
            Row styled = rows.get(child);
            if (styled == null || styled.special != special || child.getBackground() != styled.surface
                    || !styled.special && styled.pinned != pinned(child)) {
                if (styled != null) styled.restore();
                styled = new Row(group, image, special);
                rows.put(child, styled);
            }
            visibleRows++;
            styled.seen = frame;
            if (timeline) {
                styled.styleComments();
                styled.styleActions();
            }
            else if (deviceList) styled.press(focused && deviceHeader.isPressed());
            else if (chats) {
                // AbsListView keeps its own pressed flag for a few frames after UP.
                if (child == releasedRow && !child.isPressed()) releasedRow = null;
                styled.press(focused && (tracking ? child == touchRow && !moved : child != releasedRow && child.isPressed()));
            }
        }
        if (visibleRows == rows.size()) return true;
        var iterator = rows.values().iterator();
        while (iterator.hasNext()) {
            Row row = iterator.next();
            if (row.seen == frame) continue;
            if (row.view == touchRow) finishTouch();
            row.restore();
            iterator.remove();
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
        int seen;
        final boolean pinned, special;
        final ViewGroup view;
        final ArrayList<MessageMenuCard.Saved> saved = new ArrayList<>();
        final Drawable surface;
        DeviceLoginBanner banner;
        WallpaperGlass glass;
        ViewGroup comments;
        int commentCount = -1;
        final ArrayList<MessageMenuCard.Saved> commentStates = new ArrayList<>();
        MomentsCommentCards commentLayout;
        MomentsActions.Button actions;

        private void styleActions() {
            if (actions == null) {
                View target = view.findViewById(MomentsActions.MORE);
                if (target instanceof android.widget.ImageView button) actions = new MomentsActions.Button(button, dark);
            }
            if (actions != null) actions.apply();
        }

        Row(ViewGroup view, View image, boolean special) {
            this(view, image, special, null);
        }

        Row(ViewGroup view, View image, boolean special, ViewGroup loginBody) {
            this.special = special;
            this.view = view;
            float density = view.getResources().getDisplayMetrics().density;
            int side = Math.round((timeline ? 8 : CARD_SIDE_DP) * density);
            int gap = Math.round((timeline ? 5 : CARD_GAP_DP) * density);
            if (deviceList) side = gap = 0; // Native device shells already have margins.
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
            if (loginBody != null) {
                banner = new DeviceLoginBanner(view, surface);
                banner.sync(loginBody);
                return;
            }
            replace(view, surface);
            // With wallpaper, the underlay tracks nested fills across adapter rebinds.
            if (deviceList) {
                for (int i = 0; i < view.getChildCount(); i++) {
                    View panel = view.getChildAt(i);
                    if (panel.getId() == DEVICE_HEADER || panel.getId() == DEVICE_HEADER_CONTAINER) replace(panel, null);
                }
            } else if (timeline || folded || image == null || special) clearPanels(view, 0);
            if (folded) {
                View line = view.findViewById(DEVICE_DIVIDER);
                if (line != null && line.getBackground() != null) replace(line, null);
            }
        }

        private Drawable card(Drawable material, int side, int gap, float density) {
            if (timeline) return new InsetDrawable(material, side, gap, side, gap);
            return new InsetDrawable(material, side, gap, side, gap) {
                final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                final android.graphics.Path bookmark = pinned ? new android.graphics.Path() : null;
                final android.graphics.Rect bookmarkBounds = pinned ? new android.graphics.Rect() : null;
                android.graphics.LinearGradient enamel;
                android.graphics.Matrix shift;
                android.graphics.LinearGradient sheen;
                int sheenWidth;

                @Override public void draw(Canvas canvas) {
                    super.draw(canvas);
                    android.graphics.Rect bounds = material.getBounds();
                    if (pinned && !bounds.isEmpty()) {
                        if (!bookmarkBounds.equals(bounds)) {
                            bookmarkBounds.set(bounds);
                            float radius = Math.min(chatRadius * density, bounds.height() * .5f);
                            float x = bounds.right - Math.max(17 * density, radius + 6 * density);
                            float y = bounds.top + .5f * density;
                            float half = 4 * density;
                            float tip = y + 10 * density;
                            bookmark.rewind();
                            bookmark.moveTo(x - half, y);
                            bookmark.lineTo(x + half, y);
                            bookmark.lineTo(x + half, tip);
                            bookmark.lineTo(x, tip - 2.5f * density);
                            bookmark.lineTo(x - half, tip);
                            bookmark.close();
                            enamel = new android.graphics.LinearGradient(x, y, x, tip,
                                    dark ? 0xff9aefd7 : 0xff51d6b3, dark ? 0xff3fbea1 : 0xff14977d,
                                    android.graphics.Shader.TileMode.CLAMP);
                        }
                        paint.setStyle(android.graphics.Paint.Style.STROKE);
                        paint.setStrokeWidth(density);
                        paint.setStrokeJoin(android.graphics.Paint.Join.ROUND);
                        paint.setColor(0xbfffffff);
                        canvas.drawPath(bookmark, paint);
                        paint.setStyle(android.graphics.Paint.Style.FILL);
                        paint.setShader(enamel);
                        paint.setAlpha(255);
                        canvas.drawPath(bookmark, paint);
                        paint.setShader(null);
                    }
                    if (progress > 0f && !bounds.isEmpty()) {
                        float span = bounds.width() * .68f;
                        if (sheen == null || sheenWidth != bounds.width()) {
                            if (shift == null) shift = new android.graphics.Matrix();
                            sheenWidth = bounds.width();
                            sheen = new android.graphics.LinearGradient(0, 0, span, span * .32f,
                                new int[]{0x00adfaff, 0x35b2efff, 0x88ffffff, 0x44e5e2ff, 0x00b4fff7},
                                null, android.graphics.Shader.TileMode.CLAMP);
                        }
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
                }
            };
        }

        private android.animation.ValueAnimator motion;
        private android.animation.ValueAnimator shimmer;
        private float sweep;
        private boolean pressed;
        private float progress, originalX, originalY;

        // Keep the sweep moving through quick releases as well as long presses.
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
                sweep = .2f;
                shimmer = android.animation.ValueAnimator.ofFloat(.2f, 1.2f);
                shimmer.setDuration(480);
                shimmer.setRepeatCount(android.animation.ValueAnimator.INFINITE);
                shimmer.setInterpolator(new android.view.animation.LinearInterpolator());
                shimmer.addUpdateListener(frame -> {
                    sweep = (float) frame.getAnimatedValue() % 1f;
                    surface.invalidateSelf();
                });
                shimmer.start();
            }
            float releaseSweep = sweep;
            // Light initial feedback; only a sustained hold reaches full pressure.
            motion = down ? android.animation.ValueAnimator.ofFloat(progress, Math.max(progress, .28f), .58f, 1f)
                    : android.animation.ValueAnimator.ofFloat(progress, 0f);
            motion.setDuration(down ? 310 : moved ? 55 : 95);
            motion.setInterpolator(down ? new android.view.animation.LinearInterpolator()
                    : new android.view.animation.DecelerateInterpolator());
            motion.addUpdateListener(anim -> {
                progress = (float) anim.getAnimatedValue();
                if (!down) sweep = releaseSweep + (1f - releaseSweep) * anim.getAnimatedFraction();
                view.setScaleX(originalX * (1f - .052f * progress));
                view.setScaleY(originalY * (1f - .082f * progress));
                if (glass != null) glass.press(progress);
                else surface.invalidateSelf();
            });
            motion.start();
        }

        private void restoreComments() {
            if (commentLayout != null) { commentLayout.restore(); commentLayout = null; }
            for (MessageMenuCard.Saved state : commentStates) state.restore();
            commentStates.clear();
            comments = null;
            commentCount = -1;
        }

        private void styleComments() {
            // Improve timeline rows draw their own final one-pixel rule in addition
            // to the list divider. Keep its space but remove the native stroke.
            for (int i = 0; i < view.getChildCount(); i++) {
                View line = view.getChildAt(i);
                if (line.getClass() == View.class && line.getWidth() >= view.getWidth() * .9f
                        && line.getHeight() > 0 && line.getHeight() <= 2 * view.getResources().getDisplayMetrics().density
                        && line.getBackground() != null) {
                    MessageMenuCard.Saved found = null;
                    for (MessageMenuCard.Saved state : saved) if (state.view == line) { found = state; break; }
                    if (found == null) replace(line, null);
                    else { found.original = line.getBackground(); found.setBackground(null); }
                }
            }
            // Improve and legacy timelines use different IDs for the likes/comment block.
            View block = view.findViewById(COMMENT_BLOCK);
            if (block == null) block = view.findViewById(ALT_COMMENT_BLOCK);
            if (!(block instanceof ViewGroup panel)) { restoreComments(); return; }
            ViewGroup replies = panel.findViewById(COMMENT_REPLIES);
            if (replies == null) replies = panel.findViewById(ALT_COMMENT_REPLIES);
            int count = replies == null ? 0 : replies.getChildCount();
            if (commentCards && replies != null) {
                if (comments != panel || commentLayout == null || !commentLayout.isFor(replies)) {
                    restoreComments();
                    comments = panel;
                    MessageMenuCard.Saved shell = new MessageMenuCard.Saved(panel);
                    commentStates.add(shell);
                    shell.setBackground(null);
                    commentLayout = new MomentsCommentCards(replies, dark);
                }
                if (panel.getBackground() != null) {
                    MessageMenuCard.Saved shell = commentStates.get(0);
                    shell.original = panel.getBackground();
                    shell.setBackground(null);
                }
                commentLayout.shiftLeftWithin(view);
                commentLayout.sync();
                return;
            }
            if (commentLayout != null) restoreComments();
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
                if (fill != null && (view == foldHost || fill.isStateful() || fill instanceof ColorDrawable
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
            if (banner != null) banner.restore();
            if (actions != null) actions.restore();
            restoreComments();
            for (MessageMenuCard.Saved state : saved) state.restore();
        }
    }
}
