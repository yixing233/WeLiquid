package dev.weliquid.feature;

import android.content.res.ColorStateList;
import android.graphics.ColorFilter;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.widget.ImageView;
import android.widget.ListAdapter;
import android.widget.ListView;
import android.widget.PopupWindow;
import android.widget.TextView;
import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import dev.weliquid.WexStore;
import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedBridge;

/** Styles the host's message and conversation action popups while keeping their click handlers. */
public final class MessageMenuCard {
    private static final int MENU_DIVIDER = 0x7f0946c8;
    private static final int MENU_DIVIDER_ALT = 0x7f0946c9;
    static final String KEY_CHAT_GLASS = "chat_message_menu_glass_enabled";
    static final String KEY_HOME_GLASS = "home_conversation_menu_glass_enabled";
    static final String KEY_HOME_SHADOW = "home_conversation_menu_shadow_enabled";
    // Verified MMPopupMenu layouts: bij (multi-row), d0j/er7 (text selection).
    static final int BODY = 0x7f09516d, ROW = 0x7f0946da, ROW_FIRST = 0x7f0946db;
    static final int ARROW_TOP = 0x7f0917b6, ARROW_BOTTOM = 0x7f0917b5;
    // bon.xml: selectable text and MMEditText populate the horizontal list after show().
    static final int SELECTION_LIST = 0x7f0959fd;
    private static final Map<PopupWindow, Session> SESSIONS = new WeakHashMap<>();
    private static boolean initialized;
    private static boolean chatGlass = true, homeGlass = true, homeShadow = true;

    private MessageMenuCard() { }

    public static synchronized void init() {
        if (initialized) return;
        initialized = true;
        refresh();
        XC_MethodHook show = new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                if (Looper.myLooper() != Looper.getMainLooper() || !(param.thisObject instanceof PopupWindow)) return;
                View anchor = param.args.length > 0 && param.args[0] instanceof View ? (View) param.args[0] : null;
                try { apply((PopupWindow) param.thisObject, anchor); }
                catch (Throwable error) {
                    release((PopupWindow) param.thisObject);
                    NavigationBarFeature.log("消息菜单卡片失败 " + error.getClass().getSimpleName());
                }
            }
            @Override protected void afterHookedMethod(MethodHookParam param) {
                if (param.hasThrowable() && param.thisObject instanceof PopupWindow) release((PopupWindow) param.thisObject);
                else if (param.thisObject instanceof PopupWindow popup) SwipeQuote.onMenu(popup);
            }
        };
        XposedBridge.hookAllMethods(PopupWindow.class, "showAtLocation", show);
        XposedBridge.hookAllMethods(PopupWindow.class, "showAsDropDown", show);
        XposedBridge.hookAllMethods(PopupWindow.class, "dismiss", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                if (!(param.thisObject instanceof PopupWindow)) return;
                PopupWindow popup = (PopupWindow) param.thisObject;
                Session session = SESSIONS.get(popup);
                // Keep the surface through the host's exit animation; detach restores the originals.
                if (session != null && !session.content.isAttachedToWindow()) release(popup);
            }
        });
    }

    public static void refresh() {
        chatGlass = WexStore.INSTANCE.getBool(KEY_CHAT_GLASS, true);
        homeGlass = WexStore.INSTANCE.getBool(KEY_HOME_GLASS, true);
        homeShadow = WexStore.INSTANCE.getBool(KEY_HOME_SHADOW, true);
        for (Session session : new ArrayList<>(SESSIONS.values())) {
            if (session.home ? homeGlass : chatGlass) session.refresh();
            else {
                PopupWindow popup = session.popup.get();
                if (popup != null) release(popup);
                else session.dispose();
            }
        }
    }

    static void apply(PopupWindow popup, View anchor) {
        if (anchor == null || (!chatGlass && !homeGlass) || SESSIONS.containsKey(popup)) return;
        View content = popup.getContentView();
        if (!(content instanceof ViewGroup)) return;
        ListView actionList = findActionList(content);
        boolean home = actionList != null && isConversationAnchor(anchor);
        if (home ? !homeGlass : !chatGlass) return;
        View root = anchor.getRootView();
        if (root == content.getRootView()) return;
        ViewGroup body = actionList;
        if (actionList != null) {
            if (!home && !isMomentsMenu(anchor, content)) return;
        } else {
            body = findBody(content);
            if (body == null) body = selectionBody(content);
            if (body == null) return;
            if (!isChatAnchor(anchor) && !isMomentsMenu(anchor, content)
                    && !(anchor != root && body.getId() == SELECTION_LIST && isChatAnchor(root))) return;
        }
        Session session = new Session(popup, content, body, root, actionList, home);
        SESSIONS.put(popup, session);
        session.start();
    }

    private static ViewGroup selectionBody(View content) {
        View list = content.findViewById(SELECTION_LIST);
        if (!(list instanceof ViewGroup group) || !"androidx.recyclerview.widget.RecyclerView".equals(list.getClass().getName()))
            return null;
        View pointer = content.findViewById(ARROW_BOTTOM);
        return pointer instanceof ImageView && pointer.getParent() == list.getParent() ? group : null;
    }

    private static boolean isMomentsMenu(View anchor, View content) {
        return InteractionGlass.moments(ChatToolbarLifecycle.findActivity(anchor.getContext()))
                || InteractionGlass.moments(ChatToolbarLifecycle.findActivity(content.getContext()));
    }

    private static ListView findActionList(View content) {
        // Conversation rows and Moments comments, images and links share this vertical menu.
        // Verified 8.0.76 hierarchy: MMPopupWindow wrapper -> MMListPopupWindow list -> menu adapter.
        if (!(content instanceof ViewGroup) || !"kc5.c5".equals(content.getClass().getName())) return null;
        ViewGroup wrapper = (ViewGroup) content;
        if (wrapper.getChildCount() != 1 || !(wrapper.getChildAt(0) instanceof ListView)) return null;
        ListView list = (ListView) wrapper.getChildAt(0);
        ListAdapter adapter = list.getAdapter();
        if (!"kc5.y3".equals(list.getClass().getName()) || adapter == null
                || !"ym5.q".equals(adapter.getClass().getName()) || adapter.getCount() == 0) return null;
        return list;
    }

    private static boolean isConversationAnchor(View anchor) {
        for (View view = anchor; view != null; view = view.getParent() instanceof View ? (View) view.getParent() : null) {
            if ("com.tencent.mm.ui.conversation.ConversationListView".equals(view.getClass().getName())) return true;
        }
        return false;
    }

    static ViewGroup findBody(View content) {
        if (!(content instanceof ViewGroup)) return null;
        View body = content.findViewById(BODY);
        if (!(body instanceof ViewGroup) || !(content.findViewById(ARROW_TOP) instanceof ImageView)) return null;
        View row = body.findViewById(ROW_FIRST);
        if (row == null) row = body.findViewById(ROW);
        return row instanceof ViewGroup && ((ViewGroup) row).getChildCount() > 0 ? (ViewGroup) body : null;
    }

    static boolean isChatAnchor(View anchor) {
        if (anchor == null) return false;
        for (View view = anchor; view != null; view = view.getParent() instanceof View ? (View) view.getParent() : null)
            if (isChatLayout(view)) return true;
        // Some selection menus pass the window decor, not the selected TextView.
        if (anchor != anchor.getRootView()) return false;
        ArrayDeque<View> queue = new ArrayDeque<>(); queue.add(anchor);
        for (int n = 0; !queue.isEmpty() && n < 800; n++) {
            View view = queue.removeFirst();
            if (view.getVisibility() != View.VISIBLE || view.getAlpha() <= 0f) continue;
            if (isChatLayout(view)) return true;
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) queue.addLast(group.getChildAt(i));
            }
        }
        return false;
    }

    private static boolean isChatLayout(View view) {
        String name = view.getClass().getName();
        return name.equals("com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout")
                || name.equals("com.tencent.mm.pluginsdk.ui.chat.ChatFooter")
                || name.equals("com.tencent.mm.ui.chatting.view.MMChattingListView");
    }

    static void release(PopupWindow popup) {
        Session session = SESSIONS.remove(popup);
        if (session != null) session.dispose();
    }

    private static void background(View view, Drawable drawable) {
        int l = view.getPaddingLeft(), t = view.getPaddingTop(), r = view.getPaddingRight(), b = view.getPaddingBottom();
        view.setBackground(drawable); view.setPadding(l, t, r, b);
    }

    private static final class Session implements View.OnAttachStateChangeListener, ViewTreeObserver.OnPreDrawListener {
        final WeakReference<PopupWindow> popup;
        final View content, source;
        final ViewGroup body;
        final ListView actionList;
        final boolean home;
        final PopupGlassSurface surface;
        final Map<View, Saved> saved = new IdentityHashMap<>();
        final ViewTreeObserver.OnPreDrawListener sourceDraw;
        final ViewOutlineProvider outline;
        final boolean clip;
        Drawable originalSelector;
        final boolean originalClipChildren, originalClipToPadding;
        final float originalElevation;
        final int originalAmbientShadow, originalSpotShadow;
        Drawable writtenSelector;
        ViewTreeObserver sourceObserver, menuObserver;
        boolean dark, disposed, shadowApplied;
        final float density;

        Session(PopupWindow popup, View content, ViewGroup body, View source, ListView actionList, boolean home) {
            this.popup = new WeakReference<>(popup); this.content = content; this.body = body; this.source = source;
            this.actionList = actionList;
            this.home = home;
            surface = new PopupGlassSurface(body, source).material(home ? "conversation_menu" : "message_menu");
            density = body.getResources().getDisplayMetrics().density;
            outline = body.getOutlineProvider(); clip = body.getClipToOutline();
            originalClipChildren = actionList != null && ((ViewGroup) content).getClipChildren();
            originalClipToPadding = actionList != null && ((ViewGroup) content).getClipToPadding();
            originalElevation = body.getElevation();
            originalAmbientShadow = body.getOutlineAmbientShadowColor();
            originalSpotShadow = body.getOutlineSpotShadowColor();
            sourceDraw = () -> { surface.invalidateBackdrop(); return true; };
        }

        void start() {
            content.addOnAttachStateChangeListener(this);
            source.addOnAttachStateChangeListener(this);
            refresh();
            listen();
        }

        void listen() {
            ViewTreeObserver next = content.getViewTreeObserver();
            // Register after attachment: Android merges a detached observer into the window observer.
            // Adding the same listener again after that merge would leave a duplicate at dismissal.
            if (content.isAttachedToWindow() && menuObserver != next) {
                if (menuObserver != null && menuObserver.isAlive()) menuObserver.removeOnPreDrawListener(this);
                menuObserver = next;
                if (next.isAlive()) next.addOnPreDrawListener(this);
            }
            next = source.getViewTreeObserver();
            if (sourceObserver != next) {
                if (sourceObserver != null && sourceObserver.isAlive()) sourceObserver.removeOnPreDrawListener(sourceDraw);
                sourceObserver = next;
                if (next.isAlive()) next.addOnPreDrawListener(sourceDraw);
            }
        }

        void refresh() {
            if (disposed) return;
            dark = SettingsTheme.isDark(body.getContext());
            surface.configure(dark, density);
            if (body.getId() == SELECTION_LIST || (actionList != null && !home)) surface.minimumOpacity(55);
            Saved host = remember(body); host.setBackground(surface);
            body.setOutlineProvider(ViewOutlineProvider.BACKGROUND); body.setClipToOutline(true);
            if (actionList != null) {
                Saved wrapper = remember(content);
                if (!wrapper.backgroundChanged) {
                    Rect padding = new Rect();
                    if (wrapper.original != null) wrapper.original.getPadding(padding);
                    // MMListPopupWindow reads these insets again when it remeasures a shown menu.
                    wrapper.setBackground(new InsetDrawable(new ColorDrawable(0),
                            padding.left, padding.top, padding.right, padding.bottom));
                }
                if (home && homeShadow) {
                    ViewGroup container = (ViewGroup) content;
                    container.setClipChildren(false);
                    container.setClipToPadding(false);
                    body.setElevation(Math.max(originalElevation, 4f * density));
                    body.setOutlineAmbientShadowColor(dark ? 0x44000000 : 0x20000000);
                    body.setOutlineSpotShadowColor(dark ? 0x66000000 : 0x40000000);
                    shadowApplied = true;
                } else restoreShadow();
            } else {
                for (int id : new int[]{ARROW_TOP, ARROW_BOTTOM}) {
                    View arrow = content.findViewById(id);
                    // Preserve the host's measured arrow slot and popup placement.
                    if (arrow instanceof ImageView) { remember(arrow); arrow.setAlpha(0f); }
                }
            }
            style(true);
        }

        Saved remember(View view) {
            Saved value = saved.get(view);
            if (value == null) { value = new Saved(view); saved.put(view, value); }
            return value;
        }

        void style(boolean refresh) {
            // WeChat may set its selector again immediately after show().
            if (actionList != null && (refresh || actionList.getSelector() != writtenSelector)) {
                if (actionList.getSelector() != writtenSelector) originalSelector = actionList.getSelector();
                writtenSelector = rowRipple();
                actionList.setSelector(writtenSelector);
            }
            ArrayDeque<View> queue = new ArrayDeque<>(); queue.add(body);
            int ink = dark ? 0xFFF2F2F2 : 0xFF191919;
            for (int n = 0; !queue.isEmpty() && n < 180; n++) {
                View view = queue.removeFirst();
                boolean listRow = actionList != null && view.getParent() == actionList;
                boolean needsStyle = refresh || !saved.containsKey(view);
                if (listRow && view.getBackground() != null) {
                    // The native adapter can reinstall its opaque row selector on a reused view.
                    Saved state = remember(view);
                    state.original = view.getBackground();
                    state.setBackground(null);
                }
                if (view != body && needsStyle) {
                    Saved state = remember(view);
                    if (!listRow) {
                        if (view.isClickable()) state.setBackground(rowRipple());
                        else if (view instanceof ViewGroup) state.setBackground(null);
                    }
                    state.tint(ink);
                    if (view.getId() == MENU_DIVIDER || view.getId() == MENU_DIVIDER_ALT)
                        state.setBackground(new ColorDrawable(dark ? 0x42FFFFFF : 0x30000000));
                }
                if (view instanceof ViewGroup) {
                    ViewGroup group = (ViewGroup) view;
                    for (int i = 0; i < group.getChildCount(); i++) queue.addLast(group.getChildAt(i));
                }
            }
        }

        private Drawable rowRipple() {
            GradientDrawable mask = new GradientDrawable();
            mask.setColor(0xFFFFFFFF);
            mask.setCornerRadius(10f * density);
            return new RippleDrawable(ColorStateList.valueOf(dark ? 0x24FFFFFF : 0x18000000), null, mask);
        }

        @Override public boolean onPreDraw() {
            if (!disposed) { style(false); surface.updatePosition(); }
            return true;
        }
        @Override public void onViewAttachedToWindow(View view) { if (!disposed) listen(); }
        @Override public void onViewDetachedFromWindow(View view) {
            PopupWindow window = popup.get();
            if (window != null) release(window); else dispose();
        }

        void dispose() {
            if (disposed) return;
            disposed = true;
            content.removeOnAttachStateChangeListener(this); source.removeOnAttachStateChangeListener(this);
            if (menuObserver != null && menuObserver.isAlive()) menuObserver.removeOnPreDrawListener(this);
            if (sourceObserver != null && sourceObserver.isAlive()) sourceObserver.removeOnPreDrawListener(sourceDraw);
            if (body.getOutlineProvider() == ViewOutlineProvider.BACKGROUND) {
                body.setOutlineProvider(outline); body.setClipToOutline(clip);
            }
            if (actionList != null) {
                if (actionList.getSelector() == writtenSelector && originalSelector != null) actionList.setSelector(originalSelector);
                restoreShadow();
            }
            for (Saved value : saved.values()) value.restore();
            saved.clear(); surface.dispose();
        }

        private void restoreShadow() {
            if (!shadowApplied) return;
            shadowApplied = false;
            ViewGroup container = (ViewGroup) content;
            container.setClipChildren(originalClipChildren);
            container.setClipToPadding(originalClipToPadding);
            body.setElevation(originalElevation);
            body.setOutlineAmbientShadowColor(originalAmbientShadow);
            body.setOutlineSpotShadowColor(originalSpotShadow);
        }
    }

    private static boolean neutral(int color) {
        int r = (color >> 16) & 255, g = (color >> 8) & 255, b = color & 255;
        return Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) < 28;
    }

    private static void setIconColor(ImageView view, int color) {
        try { view.getClass().getMethod("setIconColor", int.class).invoke(view, color); }
        catch (ReflectiveOperationException ignored) { }
    }

    static final class Saved {
        final View view;
        Drawable original;
        final float alpha;
        final ColorStateList textColors, imageTint;
        final ColorFilter imageFilter;
        Integer iconColor;
        Drawable writtenBackground;
        ColorStateList writtenText, writtenTint;
        boolean backgroundChanged;
        Saved(View view) {
            this.view = view; original = view.getBackground(); alpha = view.getAlpha();
            textColors = view instanceof TextView ? ((TextView) view).getTextColors() : null;
            imageTint = view instanceof ImageView ? ((ImageView) view).getImageTintList() : null;
            imageFilter = view instanceof ImageView ? ((ImageView) view).getColorFilter() : null;
            if (view instanceof ImageView) {
                try { iconColor = (Integer) view.getClass().getMethod("getIconColor").invoke(view); }
                catch (ReflectiveOperationException ignored) { }
            }
        }
        void tint(int ink) {
            if (view instanceof TextView && neutral(textColors.getDefaultColor())) {
                writtenText = ColorStateList.valueOf(ink);
                ((TextView) view).setTextColor(writtenText);
            }
            if (view instanceof ImageView && (iconColor == null || neutral(iconColor))) {
                writtenTint = ColorStateList.valueOf(ink);
                ((ImageView) view).setImageTintList(writtenTint);
                if (iconColor != null) setIconColor((ImageView) view, ink);
            }
        }
        void setBackground(Drawable drawable) {
            writtenBackground = drawable; backgroundChanged = true; background(view, drawable);
        }
        void restore() {
            if (backgroundChanged && view.getBackground() == writtenBackground) background(view, original);
            if ((view.getId() == ARROW_TOP || view.getId() == ARROW_BOTTOM) && view.getAlpha() == 0f) view.setAlpha(alpha);
            if (writtenText != null && ((TextView) view).getTextColors() == writtenText) ((TextView) view).setTextColor(textColors);
            if (writtenTint != null && ((ImageView) view).getImageTintList() == writtenTint) {
                ImageView image = (ImageView) view; image.setImageTintList(imageTint);
                if (iconColor != null) setIconColor(image, iconColor);
                image.setColorFilter(imageFilter);
            }
        }
    }
}
