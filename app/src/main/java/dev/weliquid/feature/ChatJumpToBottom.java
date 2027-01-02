package dev.weliquid.feature;

import android.graphics.Color;
import android.graphics.Rect;
import android.view.Gravity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.WeakHashMap;
import dev.weliquid.WexStore;
import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedBridge;

final class ChatJumpToBottom implements View.OnAttachStateChangeListener, ViewTreeObserver.OnPreDrawListener {
    static final String KEY = "chat_jump_to_bottom";
    private static final WeakHashMap<View, WeakReference<ChatJumpToBottom>> active = new WeakHashMap<>();
    private static boolean enabled;
    private final View list;
    private final ChatBottomScroll scroll;
    private final FrameLayout host;
    private final View button;
    private final View footer;
    private final ChatGlassSurface glass;
    private final Rect visible = new Rect();
    private final int[] pos = new int[2];
    private boolean movedAway;
    private boolean showRequested;
    private final LayoutSafeUpdate layoutUpdate = new LayoutSafeUpdate(this::syncButton);

    static void init(ClassLoader loader) throws ReflectiveOperationException {
        refresh();
        Class<?> type = loader.loadClass("com.tencent.mm.pluginsdk.ui.tools.ChattingRecyclerView");
        XposedBridge.hookMethod(type.getSuperclass().getDeclaredMethod("d0", int.class, int.class), new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam call) {
                if (!enabled || call.hasThrowable() || !type.isInstance(call.thisObject)) return;
                View list = (View) call.thisObject;
                if (!list.isShown() || !list.isAttachedToWindow()) return;
                WeakReference<ChatJumpToBottom> ref = active.get(list);
                ChatJumpToBottom control = ref == null ? null : ref.get();
                int dy = (Integer) call.args[1];
                if (control == null) {
                    if (dy >= 0 || !list.canScrollVertically(1) ||
                            !(list.getRootView() instanceof FrameLayout host)) return;
                    control = new ChatJumpToBottom(list, host);
                    active.put(list, new WeakReference<>(control));
                }
                control.scrolled(dy);
            }
        });
    }

    static void refresh() {
        enabled = WexStore.INSTANCE.getBool(KEY, false);
        if (!enabled) for (var ref : new ArrayList<>(active.values())) {
            ChatJumpToBottom control = ref.get();
            if (control != null) control.remove();
        }
    }

    private ChatJumpToBottom(View list, FrameLayout host) {
        this.list = list;
        scroll = new ChatBottomScroll(list);
        this.host = host;
        footer = FloatingChatFooterFeature.visibleFooter(list.getRootView());
        boolean dark = SettingsTheme.isDark(list.getContext());
        button = new View(list.getContext()) {
            final android.graphics.Paint stroke = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            final android.graphics.Path chevron = new android.graphics.Path();
            @Override protected void onDraw(android.graphics.Canvas canvas) {
                super.onDraw(canvas);
                stroke.setColor(dark ? Color.WHITE : 0xFF303B35);
                stroke.setStyle(android.graphics.Paint.Style.STROKE);
                stroke.setStrokeWidth(dp(2));
                stroke.setStrokeCap(android.graphics.Paint.Cap.ROUND);
                stroke.setStrokeJoin(android.graphics.Paint.Join.ROUND);
                chevron.rewind();
                chevron.moveTo(getWidth() * .34f, getHeight() * .44f);
                chevron.lineTo(getWidth() * .50f, getHeight() * .60f);
                chevron.lineTo(getWidth() * .66f, getHeight() * .44f);
                canvas.drawPath(chevron, stroke);
            }
        };
        button.setContentDescription("回到最新消息");
        button.setElevation(dp(4));
        glass = new ChatGlassSurface(button, footer == null ? list : footer).material("chat_toolbar");
        float density = list.getResources().getDisplayMetrics().density;
        glass.configure(dark ? 0xFF242424 : 0xFFF7F7F7, dp(18), density, dark,
                ChatGlassSurface.LIQUID, ChatGlassSurface.blurRadiusDp("chat_toolbar", ChatGlassSurface.LIQUID));
        button.setBackground(glass);
        button.setOnClickListener(v -> jump());
        list.addOnAttachStateChangeListener(this);
    }

    private int dp(int value) { return Math.round(value * list.getResources().getDisplayMetrics().density); }

    private void scrolled(int dy) {
        if (dy != 0 && button.getParent() != null) glass.refresh();
        if (!list.canScrollVertically(1)) { movedAway = false; hide(); }
        else if (dy < 0) { movedAway = true; hide(); }
        else if (dy > 0 && movedAway && button.getParent() == null) {
            showRequested = true;
            syncButton();
        }
    }

    // RecyclerView can report a scroll or detach during DecorView.layoutChildren().
    // Mutating the decor there invalidates FrameLayout's cached child count.
    private void syncButton() {
        if (layoutUpdate.defer(host)) return;
        if (!showRequested || !enabled || !list.isAttachedToWindow() || !list.isShown()
                || !list.canScrollVertically(1) || ChatMediaOverlay.visible(host)) {
            if (button.getParent() == host) {
                var observer = host.getViewTreeObserver();
                if (observer.isAlive()) observer.removeOnPreDrawListener(this);
                host.removeView(button);
                glass.stop();
            }
        } else if (button.getParent() == null) {
            // Capture the chat subtree containing both wallpaper and native messages.
            // The decor-hosted button is outside it and cannot capture itself.
            for (View source = list; source != null;
                 source = source.getParent() instanceof View ? (View) source.getParent() : null) {
                if (source.getClass().getName().equals("com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout")) {
                    glass.backdrop(source, source);
                    break;
                }
            }
            host.addView(button, new FrameLayout.LayoutParams(dp(36), dp(36), Gravity.TOP | Gravity.LEFT));
            host.getViewTreeObserver().addOnPreDrawListener(this);
            onPreDraw();
        }
    }

    @Override public boolean onPreDraw() {
        if (!list.isShown() || !list.canScrollVertically(1) || !list.getLocalVisibleRect(visible)) {
            hide();
            return true;
        }
        list.getLocationOnScreen(pos);
        visible.offset(pos[0], pos[1]);
        int bottom = visible.bottom;
        if (footer != null && footer.isShown()) {
            footer.getLocationOnScreen(pos);
            if (pos[1] > visible.top) bottom = Math.min(bottom, pos[1]);
        } else bottom -= dp(48);
        host.getLocationOnScreen(pos);
        button.setX(visible.right - pos[0] - dp(48));
        button.setY(Math.max(visible.top, bottom - dp(46)) - pos[1]);
        return true;
    }

    private void jump() {
        try {
            if (!scroll.start()) return;
            movedAway = false;
            hide();
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            android.widget.Toast.makeText(list.getContext(), "未能定位最新消息", android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    private void hide() {
        showRequested = false;
        if (button.getParent() == host) syncButton();
    }

    private void remove() {
        scroll.cancel();
        hide();
        list.removeOnAttachStateChangeListener(this);
        active.remove(list);
    }
    @Override public void onViewAttachedToWindow(View view) {}
    @Override public void onViewDetachedFromWindow(View view) { remove(); }
}
