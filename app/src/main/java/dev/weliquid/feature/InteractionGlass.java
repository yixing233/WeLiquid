package dev.weliquid.feature;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.view.WindowManager.LayoutParams;
import android.view.WindowInsets;
import android.widget.PopupWindow;

import java.util.ArrayList;
import java.util.WeakHashMap;

import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedBridge;

/** Decoration only. WeChat owns all button listeners, text editing and panel transitions. */
final class InteractionGlass {
    private static final int TIMELINE_LIST = 0x7f09389d;
    private static final String SNS = "com.tencent.mm.plugin.sns.ui.";
    private static final String DETAIL = SNS + "SnsCommentDetailUI";
    // WeChat 8.0.76 uses the same menu ID in timeline rows and standalone popups.
    private static final int MENU = 0x7f0902e9, LIKE = 0x7f09031c, COMMENT = 0x7f0902f8;
    private static final int FOOTER = 0x7f0913ca, BAR = 0x7f0931c4, EDITOR = 0x7f0902ea;
    private static final WeakHashMap<View, Boolean> watched = new WeakHashMap<>();

    private InteractionGlass() { }

    private static void selectCall(View root, Activity activity, ChatToolbarFeature.CallChoice call) {
        root.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                root.getViewTreeObserver().removeOnPreDrawListener(this);
                if (!root.isAttachedToWindow() || !call.valid(activity)) return true;
                View[] options = new View[2];
                if (!collectCalls(root, options) || options[0] == null || options[1] == null) return true;
                View target = options["视频通话".equals(call.label()) ? 0 : 1];
                for (View v = target; v != null && v != root && v.isEnabled();
                        v = v.getParent() instanceof View parent ? parent : null) {
                    if (v.hasOnClickListeners()) return !v.performClick();
                    if (v.getParent() instanceof android.widget.AdapterView<?> list) {
                        int pos = list.getPositionForView(v);
                        if (pos < 0 || pos >= list.getCount()) break;
                        return !list.performItemClick(v, pos, list.getItemIdAtPosition(pos));
                    }
                }
                return true;
            }
        });
    }

    private static boolean collectCalls(View view, View[] options) {
        if (view.getVisibility() != View.VISIBLE) return true;
        if (view instanceof android.widget.TextView text) {
            String label = text.getText().toString().trim();
            if (label.isEmpty() || "取消".equals(label)) return true;
            int index = "视频通话".equals(label) ? 0 : "语音通话".equals(label) ? 1 : -1;
            if (index < 0 || options[index] != null) return false;
            options[index] = view;
        } else if (view instanceof android.view.ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++)
                if (!collectCalls(group.getChildAt(i), options)) return false;
        }
        return true;
    }

    static boolean menus, motion, deletion, forwarding;
    static void refresh() {
        menus = dev.weliquid.WexStore.INSTANCE.getBool("sheet_glass_enabled", false);
        forwarding = dev.weliquid.WexStore.INSTANCE.getBool("forward_sheet_enabled", false);
        motion = dev.weliquid.WexStore.INSTANCE.getBool("sheet_motion_enabled", false);
        deletion = dev.weliquid.WexStore.INSTANCE.getBool("delete_card_enabled", false);
    }

    static void init() {
        refresh();
        SheetMotion.hook();
        XposedBridge.hookAllMethods(Activity.class, "onResume", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                Activity activity = (Activity) param.thisObject;
                if (!moments(activity) || activity.getWindow() == null) return;
                View decor = activity.getWindow().getDecorView();
                if (watched.put(decor, true) == null) new Page(decor, DETAIL.equals(activity.getClass().getName()));
            }
        });
        // Dialog.show invokes onStart after creating the content and before WindowManager.addView.
        XposedBridge.hookAllMethods(Dialog.class, "onStart", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                if (param.hasThrowable() || !(param.thisObject instanceof Dialog dialog)) return;
                android.view.Window window = dialog.getWindow();
                if (window == null || window.peekDecorView() == null) return;
                View decor = window.peekDecorView();
                if (deletion || menus || forwarding) ActionSheet.prepare(window, decor);
            }
        });
        XC_MethodHook show = new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                if (param.hasThrowable()) return;
                View content;
                Activity activity;
                if (param.thisObject instanceof Dialog dialog) {
                    if (dialog.getWindow() == null) return;
                    content = dialog.getWindow().getDecorView();
                    activity = dialog.getOwnerActivity();
                } else {
                    content = ((PopupWindow) param.thisObject).getContentView();
                    activity = param.args.length > 0 && param.args[0] instanceof View anchor
                            ? ChatToolbarLifecycle.findActivity(anchor.getContext()) : null;
                }
                if (content == null) return;
                if (activity == null) activity = ChatToolbarLifecycle.findActivity(content.getContext());
                if (activity == null || activity.getWindow() == null) return;
                android.view.Window host = activity.getWindow();
                View source = host.getDecorView();
                var call = ChatToolbarFeature.claimCall(activity);
                if (call != null) selectCall(content, activity, call);
                boolean sns = moments(activity);
                Dialog dialog = param.thisObject instanceof Dialog owner ? owner : null;
                if (dialog != null) {
                    if (!menus && !deletion && !forwarding) return;
                    content.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                        @Override public boolean onPreDraw() {
                            content.getViewTreeObserver().removeOnPreDrawListener(this);
                            if (!source.isAttachedToWindow()) return true;
                            ActionSheet sheet = ActionSheet.match(content);
                            if (sheet != null && sheet.install(dialog, host)) return false;

                            return true;
                        }
                    });
                    return;
                }
                if (!sns && (!FloatingChatFooterFeature.hasVisibleFooter(source.getRootView())
                        || !VoiceRecordingGlass.enabled())) return;
                if (sns && content.findViewById(MENU) != null && content.findViewById(LIKE) != null
                        && content.findViewById(COMMENT) != null) MomentsActions.track(content);
                content.post(() -> {
                    if (!content.isAttachedToWindow() || !source.isAttachedToWindow()) return;
                    if (sns) {
                        View menu = content.findViewById(MENU);
                        if (menu != null) styleMenu(menu, source);
                    } else if (content.getRootView() != source.getRootView()) {
                        VoiceRecordingGlass.install(content, host);
                    }
                });
            }
        };
        XposedBridge.hookAllMethods(Dialog.class, "show", show);
        XposedBridge.hookAllMethods(PopupWindow.class, "showAtLocation", show);
        XposedBridge.hookAllMethods(PopupWindow.class, "showAsDropDown", show);
    }

    static boolean moments(Activity activity) {
        if (activity == null) return false;
        String name = activity.getClass().getName();
        return DETAIL.equals(name) || (SNS + "SnsTimeLineUI").equals(name)
                || (SNS + "improve.ImproveSnsTimelineUI").equals(name);
    }

    private static final WeakHashMap<View, Boolean> prepared = new WeakHashMap<>();

    static void prepareWindow(android.view.Window window, View decor) {
        prepareWindow(window, decor, true);
    }

    static void prepareWindow(android.view.Window window, View decor, boolean anchored) {
        if (prepared.put(decor, true) != null) return;
        LayoutParams params = window.getAttributes();
        int flags = LayoutParams.FLAG_DIM_BEHIND | LayoutParams.FLAG_BLUR_BEHIND;
        int previousFlags = params.flags & flags;
        int animation = params.windowAnimations;
        if (anchored && motion && menus) window.setWindowAnimations(0);
        int format = params.format;
        float amount = params.dimAmount;
        Drawable background = decor.getBackground();
        ColorDrawable transparent = new ColorDrawable(0);
        window.clearFlags(flags);
        window.setDimAmount(0f);
        window.setBackgroundDrawable(transparent);
        window.setFormat(android.graphics.PixelFormat.TRANSLUCENT);
        decor.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) { }
            @Override public void onViewDetachedFromWindow(View view) {
                view.removeOnAttachStateChangeListener(this);
                prepared.remove(view);
                if (view.getBackground() == transparent) window.setBackgroundDrawable(background);
                if (window.getAttributes().dimAmount == 0f) window.setDimAmount(amount);
                if (window.getAttributes().format == android.graphics.PixelFormat.TRANSLUCENT) window.setFormat(format);
                if (window.getAttributes().windowAnimations == 0) window.setWindowAnimations(animation);
                window.addFlags(previousFlags);
            }
        });
    }

    private static void styleMenu(View menu, View source) {
        if (menu.getBackground() instanceof ChatGlassSurface || menu.getBackground() instanceof PopupGlassSurface
                || menu.findViewById(LIKE) == null || menu.findViewById(COMMENT) == null) return;
        new Card(menu, source, "message_menu").styleChildren(menu, true);
    }

    static final class Card implements View.OnAttachStateChangeListener {
        final ArrayList<MessageMenuCard.Saved> saved = new ArrayList<>();
        final ViewOutlineProvider outline;
        final boolean clip, dark;
        final Drawable surface;

        Card(View body, View source, String material) { this(body, source, material, null); }

        Card(View body, android.view.Window host) {
            this(body, host, "message_menu");
        }

        Card(View body, android.view.Window host, String material) {
            this(body, host.getDecorView(), material, host);
        }

        private Card(View body, View source, String material, android.view.Window host) {
            dark = SettingsTheme.isDark(body.getContext());
            float density = body.getResources().getDisplayMetrics().density;
            outline = body.getOutlineProvider();
            clip = body.getClipToOutline();
            if (source != null && source.getRootView() != body.getRootView()) {
                if (host != null) {
                    surface = new SheetGlassSurface(body, host, material, dark, density);
                } else {
                    PopupGlassSurface popup = new PopupGlassSurface(body, source).material(material);
                    popup.configure(dark, density);
                    surface = popup;
                }
            } else {
                ChatGlassSurface glass = new ChatGlassSurface(body).material(material);
                int mode = ChatGlassSurface.mode(material);
                glass.configure(dark ? 0xff191919 : 0xfff7f7f7, 18f * density, density, dark, mode,
                        ChatGlassSurface.blurRadiusDp(material, mode));
                surface = glass;
            }
            body.addOnAttachStateChangeListener(this);
            save(body).setBackground(surface);
            body.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
            body.setClipToOutline(true);
        }

        MessageMenuCard.Saved save(View view) {
            MessageMenuCard.Saved state = new MessageMenuCard.Saved(view);
            saved.add(state);
            return state;
        }

        void styleChildren(View parent, boolean menu) {
            if (!(parent instanceof ViewGroup group)) return;
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                MessageMenuCard.Saved state = save(child);
                if (child.isClickable()) {
                    ColorStateList press = ColorStateList.valueOf(dark ? 0x24ffffff : 0x18000000);
                    state.setBackground(new RippleDrawable(press, null, new ColorDrawable(0xffffffff)));
                } else if (child instanceof ViewGroup) state.setBackground(null);
                if (menu) state.tint(dark ? 0xffeeeeee : 0xff191919);
                styleChildren(child, menu);
            }
        }

        @Override public void onViewAttachedToWindow(View view) { }
        @Override public void onViewDetachedFromWindow(View view) {
            view.removeOnAttachStateChangeListener(this);

            if (surface instanceof PopupGlassSurface popup) popup.dispose();
            if (surface instanceof ChatGlassSurface glass) glass.stop();
            if (view.getBackground() == surface) {
                view.setOutlineProvider(outline);
                view.setClipToOutline(clip);
            }
            for (MessageMenuCard.Saved state : saved) state.restore();
        }
    }

    private static final class Page implements ViewTreeObserver.OnGlobalLayoutListener,
            ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
        final View decor;
        final boolean detail;
        final ColorDrawable gap = new ColorDrawable();
        View bar;
        boolean filling;

        Page(View decor, boolean detail) {
            this.decor = decor;
            this.detail = detail;
            decor.addOnAttachStateChangeListener(this);
            decor.getViewTreeObserver().addOnGlobalLayoutListener(this);
            if (detail) decor.getViewTreeObserver().addOnPreDrawListener(this);
            decor.post(this::onGlobalLayout);
        }

        @Override public void onGlobalLayout() {
            if (!decor.isAttachedToWindow()) return;
            findMenus(decor);
            View footer = decor.findViewById(FOOTER);
            if (footer == null || !(SNS + "SnsCommentFooter").equals(footer.getClass().getName())) {
                bar = null;
                return;
            }
            bar = footer.findViewById(BAR);
            if (bar == null || !bar.isShown() || bar.getBackground() instanceof ChatGlassSurface) return;
            View editor = bar.findViewById(EDITOR);
            if (editor == null || !(editor.getParent() instanceof View field)) return;
            Card card = new Card(bar, (View) null, "chat_footer");
            GradientDrawable inset = new GradientDrawable();
            inset.setCornerRadius(12f * bar.getResources().getDisplayMetrics().density);
            inset.setColor(card.dark ? 0x21ffffff : 0xaaffffff);
            card.save(field).setBackground(inset);
            card.save(editor).setBackground(null);
        }

        private void findMenus(View view) {
            if (!(view instanceof ViewGroup group) || view.getVisibility() != View.VISIBLE) return;
            if (!detail && (view.getId() == TIMELINE_LIST || view instanceof android.widget.ListView
                    && view.getWidth() >= decor.getWidth() * .9f && view.getHeight() >= decor.getHeight() * .5f))
                FeedCards.watch(group, true);
            if (view.getId() == MENU) {
                styleMenu(view, null);
                return;
            }
            for (int i = 0; i < group.getChildCount(); i++) findMenus(group.getChildAt(i));
        }

        // The detail scroller moves the composer, but its clipped viewport and the
        // reserve below it stay put. Walk layout coordinates, ignoring scrollY and
        // transient translations. A full-page clipping parent can end before BAR.
        private int detailBottom(int bottom, int limit) {
            int edge = bar.getHeight();
            int viewport = Integer.MAX_VALUE;
            for (View v = bar; v != decor; ) {
                if (!(v.getParent() instanceof ViewGroup parent)) return bottom;
                edge += v.getTop();
                if (viewport != Integer.MAX_VALUE) viewport += v.getTop();
                if (parent != decor && parent.getClipChildren()
                        && parent.getHeight() > decor.getHeight() / 2
                        && parent.getWidth() >= decor.getWidth() * .9f) {
                    viewport = Math.min(viewport, parent.getHeight());
                }
                v = parent;
            }
            if (viewport < bottom && viewport >= bottom - limit) return viewport;
            return edge;
        }

        @Override public boolean onPreDraw() {
            WindowInsets insets = decor.getRootWindowInsets();
            if (bar == null || !bar.isShown() || !bar.isAttachedToWindow() || insets == null
                    || insets.isVisible(WindowInsets.Type.ime())) {
                clearGap();
                return true;
            }
            int bottom = decor.getHeight() - insets.getInsets(WindowInsets.Type.navigationBars()).bottom;
            int limit = Math.round(80f * decor.getResources().getDisplayMetrics().density);
            int top = detailBottom(bottom, limit);
            // Only fill the short, empty keyboard reserve between the composer and system strip.
            // A raised emoji/photo panel owns its own space.
            if (top <= 0 || bottom <= top || bottom - top > limit) {
                clearGap();
                return true;
            }
            if (!filling) {
                gap.setColor(SettingsTheme.isDark(decor.getContext()) ? 0xff1e1e1e : 0xfff7f7f7);
                decor.getOverlay().add(gap);
                filling = true;
            }
            android.graphics.Rect bounds = gap.getBounds();
            if (bounds.top != top || bounds.bottom != bottom || bounds.right != decor.getWidth())
                gap.setBounds(0, top, decor.getWidth(), bottom);
            return true;
        }

        private void clearGap() {
            if (filling) decor.getOverlay().remove(gap);
            filling = false;
        }

        @Override public void onViewAttachedToWindow(View view) { }
        @Override public void onViewDetachedFromWindow(View view) {
            clearGap();
            watched.remove(view);
            view.removeOnAttachStateChangeListener(this);
            ViewTreeObserver tree = view.getViewTreeObserver();
            if (tree.isAlive()) {
                tree.removeOnGlobalLayoutListener(this);
                if (detail) tree.removeOnPreDrawListener(this);
            }
        }
    }
}
