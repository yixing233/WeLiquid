package dev.weliquid.feature;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RecordingCanvas;
import android.graphics.RenderNode;
import android.graphics.Outline;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.RelativeLayout;
import android.widget.TextView;

import java.util.IdentityHashMap;

import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedBridge;
import dev.weliquid.xposed.XposedHelpers;

final class ChatAlbumSheet {
    static final int CHAT_GRID = 0x7e031032;
    private static final int HEADER_ENTRY = 0x7e031035;
    private ChatAlbumSheet() {}

    static void endHeaderEntry(Activity preview) {
        View decor = preview.getWindow().peekDecorView();
        if (decor != null && decor.getTag(HEADER_ENTRY) instanceof Controls controls) controls.finishHeaderEntry();
    }

    static void init(ClassLoader loader) {
        XposedHelpers.findAndHookMethod("com.tencent.mm.plugin.gallery.ui.AlbumPreviewUI", loader,
                "onCreate", Bundle.class, new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                Activity picker = (Activity) param.thisObject;
                if (param.hasThrowable() || picker.isFinishing() || !fromChat(picker.getIntent())) return;
                Window window = picker.getWindow();
                int height = sheetHeight(picker);
                if (height <= 0) return;
                window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                window.setDimAmount(0f);
                new Controls(picker, false);
                if (!picker.setTranslucent(true)) return;
                window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                window.setGravity(Gravity.BOTTOM);
                window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, height);
                picker.setFinishOnTouchOutside(true);
                View decor = window.getDecorView();
                decor.setTag(CHAT_GRID, true);
                float radius = 24 * decor.getResources().getDisplayMetrics().density;
                decor.setOutlineProvider(new ViewOutlineProvider() {
                    @Override public void getOutline(View view, Outline outline) {
                        outline.setRoundRect(0, 0, view.getWidth(), view.getHeight() + (int) radius, radius);
                    }
                });
                decor.setClipToOutline(true);
                decor.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
                    if (r - l == oldR - oldL && b - t == oldB - oldT) return;
                    int newHeight = sheetHeight(picker);
                    if (newHeight != window.getAttributes().height) {
                        window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, newHeight);
                    }
                });
            }
        });
        // The spacer between thumbnails is painted over the grid after its children.
        // Leave the item offsets intact and expose the white backing on this grid only.
        Class<?> divider = XposedHelpers.findClassIfExists("a43.h2", loader);
        if (divider != null) XposedBridge.hookAllMethods(divider, "onDrawOver", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                if (param.args.length == 3 && param.args[1] instanceof View grid
                        && Boolean.TRUE.equals(grid.getTag(CHAT_GRID))) param.setResult(null);
            }
        });
        XposedHelpers.findAndHookMethod("com.tencent.mm.plugin.gallery.ui.ImagePreviewUI", loader,
                "onCreate", Bundle.class, new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                Activity preview = (Activity) param.thisObject;
                if (param.hasThrowable() || preview.isFinishing()) return;
                Intent intent = preview.getIntent();
                if (TextUtils.isEmpty(intent.getStringExtra("GalleryUI_ToUser"))) return;
                int source = intent.getIntExtra("query_source_type", -1);
                if (source == 3 || source == 12 || (source == -1 && preview.getCallingActivity() != null
                        && preview.getCallingActivity().getClassName().equals("com.tencent.mm.plugin.gallery.ui.AlbumPreviewUI"))) {
                    new Controls(preview, true);
                }
            }
        });
        AlbumPreviewMotion.hook();
    }

    private static final class Controls implements ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
        private static final int ALBUM_ROOT = 0x7f0959ac, GRID = 0x7f094643;
        private static final int PREVIEW = 0x7f094651, RAW = 0x7f094e73, SEND = 0x7f094c5a;
        private static final int[] PANELS = {0x7f090303, 0x7f090340, 0x7f095cd7,
                0x7f0966ea, 0x7f090306, 0x7f09035e, 0x7f09035f, 0x7f090339};
        private static final int[] LABELS = {0x7f094e76, 0x7f094e75, 0x7f09030f, 0x7f090341, 0x7f09463f,
                0x7f0966ed, 0x7f0966fa, 0x7f096700, 0x7f090305, 0x7f09035e, 0x7f09035f, 0x7f090339,
                0x7f090334};
        private final IdentityHashMap<View, AlbumButton> actions = new IdentityHashMap<>();
        private final View decor;
        private final boolean previewPage;
        private final ColorStateList ink = colors(0xff24282e);
        private final ColorStateList sendInk = colors(Color.WHITE);
        private View album, toolbar, footer, rawPanel;
        private View gridFrame;
        private int gestureInset;
        private boolean clipGridPadding;
        private ViewGroup grid;
        private final PreviewGlass previewGlass = new PreviewGlass();
        private final AlbumPreviewMotion motion;
        private int headerWait;
        private boolean headerReady;
        private final int[] headerAt = new int[2];
        private long headerDeadline;
        private float headerOffset;
        private View edgeWrapper;
        private final Rect headerClip = new Rect();
        private View pager;
        private MomentsTopBarCards.Icon backIcon;
        private View backTarget;
        private float backShift;
        private final int[] backAt = new int[2];
        private RelativeLayout rawControl;
        private final Window window;
        private final Activity picker;
        private FolderMenu folders;
        private int footerWidth, actionHeight;
        private TextView leftAction;
        private int attempts;

        Controls(Activity picker, boolean previewPage) {
            this.picker = picker;
            this.previewPage = previewPage;
            window = picker.getWindow();
            decor = window.getDecorView();
            motion = previewPage ? AlbumPreviewMotion.begin(picker) : null;
            try {
                XposedHelpers.callMethod(picker, "setActionbarColor", previewPage ? Color.TRANSPARENT : Color.WHITE);
            } catch (Throwable ignored) {
                // Custom toolbars are styled directly once laid out.
            }
            if (previewPage) {
                decor.setTag(HEADER_ENTRY, this);
                window.setStatusBarContrastEnforced(false);
                window.setStatusBarColor(Color.TRANSPARENT);
            }
            window.setNavigationBarContrastEnforced(false);
            window.setNavigationBarColor(Color.TRANSPARENT);
            WindowInsetsController controller = window.getInsetsController();
            int lightNav = WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            if (controller != null) controller.setSystemBarsAppearance(lightNav, lightNav);
            decor.addOnAttachStateChangeListener(this);
            if (decor.isAttachedToWindow()) onViewAttachedToWindow(decor);
        }

        private static ColorStateList colors(int active) {
            return new ColorStateList(new int[][]{{-android.R.attr.state_enabled}, {}}, new int[]{0xff969ca3, active});
        }

        @Override public void onViewAttachedToWindow(View view) {
            decor.getViewTreeObserver().addOnPreDrawListener(this);
        }

        @Override public void onViewDetachedFromWindow(View view) {
            if (previewPage) finishHeaderEntry();
            if (motion != null) motion.dispose();
            releaseGridInset();
            if (decor.getViewTreeObserver().isAlive()) decor.getViewTreeObserver().removeOnPreDrawListener(this);
            for (AlbumButton action : actions.values()) action.dispose();
            actions.clear();
            if (folders != null) folders.dispose();
            folders = null;
            if (edgeWrapper != null && !headerClip.isEmpty()) edgeWrapper.setClipBounds(null);
            headerClip.setEmpty();
            edgeWrapper = null;
            releasePreview();
            rawControl = null;
            leftAction = null;
            if (grid != null) grid.setTag(CHAT_GRID, null);
            grid = null;
            album = toolbar = null;
            attempts = 0;
        }

        private void action(View target) {
            action(target, false);
        }

        private void action(View target, boolean circular) {
            if (target == null || target.getBackground() instanceof AlbumButton) return;
            AlbumButton old = actions.remove(target);
            if (old != null) old.dispose();
            AlbumButton lens = new AlbumButton(target, previewPage, circular);
            actions.put(target, lens);
            target.setBackgroundTintList(null);
            DiscoverPageCards.setBackgroundKeepingPadding(target, lens);
        }

        private void white(View v) {
            if (v != null && !(v.getBackground() instanceof ColorDrawable c && c.getColor() == Color.WHITE))
                DiscoverPageCards.setBackgroundKeepingPadding(v, new ColorDrawable(Color.WHITE));
        }

        private static void clear(View view) {
            if (view != null && view.getBackground() != null)
                DiscoverPageCards.setBackgroundKeepingPadding(view, null);
        }

        private void transparentHeader() {
            if (toolbar.getParent() instanceof View parent && parent.getId() == 0x7f0900d5) clear(parent);
            clear(toolbar);
        }

        private void styleHeader(View view) {
            if (view instanceof TextView text) {
                text.setTextColor(ink);
            } else if (view instanceof ImageView image) {
                image.setImageTintList(ink);
            } else if (view instanceof ViewGroup group) {
                if (group.getClass().getName().equals("com.tencent.mm.ui.widget.AlbumChooserView")
                        && group.getChildCount() > 0) {
                    action(group.getChildAt(0));
                }
                for (int i = 0; i < group.getChildCount(); i++) styleHeader(group.getChildAt(i));
            }
        }

        private void releaseGridInset() {
            if (gridFrame == null) return;
            applyGridInset(0);
            GestureNavigationApply.releaseChat(album);
            gridFrame = null;
        }

        private void applyGridInset(int inset) {
            if (gestureInset == inset || !(album instanceof ViewGroup root)
                    || !(gridFrame.getLayoutParams() instanceof ViewGroup.MarginLayoutParams params)) return;
            int change = inset - gestureInset;
            if (gestureInset == 0) clipGridPadding = root.getClipToPadding();
            gestureInset = inset;
            root.setPadding(root.getPaddingLeft(), root.getPaddingTop(), root.getPaddingRight(),
                    root.getPaddingBottom() + change);
            root.setClipToPadding(inset == 0 && clipGridPadding);
            params.bottomMargin -= change;
            gridFrame.setLayoutParams(params);
        }

        private void extendGrid() {
            WindowInsets insets = decor.getRootWindowInsets();
            if (gridFrame == null || insets == null) return;
            int inset = insets.getInsets(WindowInsets.Type.tappableElement()).bottom == 0
                    ? insets.getInsets(WindowInsets.Type.navigationBars()).bottom : 0;
            if (gestureInset == inset || (gestureInset == 0 && edgeWrapper.getPaddingBottom() != inset)) return;
            GestureNavigationApply.applyChat(album, picker);
            if (inset == 0 || edgeWrapper.getPaddingBottom() == 0) applyGridInset(inset);
        }

        private void styleSheet() {
            // The root and the individual placeholder rows have separate dark fills.
            if (album == null || !album.isAttachedToWindow()) {
                releaseGridInset();
                album = decor.findViewById(ALBUM_ROOT);
                if (album != null) {
                    grid = album.findViewById(GRID) instanceof ViewGroup items ? items : null;
                    for (View v = grid; v != null && v.getId() != 0x7f09309d
                            && v != decor && v.getParent() instanceof View parent; v = parent)
                        clear(v);
                    edgeWrapper = decor.findViewById(0x7f09309d);
                    if (edgeWrapper != null) {
                        white(edgeWrapper);
                        gridFrame = album.findViewById(0x7f094644);
                        try { XposedHelpers.callMethod(edgeWrapper, "setNavigationBarBackgroundColor", Color.TRANSPARENT); }
                        catch (Throwable ignored) { }
                    }
                    if (grid != null) grid.setTag(CHAT_GRID, true);
                    if (folders != null) folders.dispose();
                    folders = FolderMenu.attach(album, grid);
                }
            }
            if (grid != null) {
                extendGrid();
                white(grid);
                styleGrid();
            }
            if (folders != null) folders.update();
            if (toolbar != null && !toolbar.isAttachedToWindow()) {
                toolbar = null;
                attempts = 0;
            }
            if (toolbar == null && attempts < 12) {
                attempts++;
                View bar = NativeTopBarCards.findTopBar(decor);
                if (bar == null) return;
                white(bar);
                styleHeader(bar);
                var icons = NativeTopBarCards.iconTargets(bar);
                if (icons.isEmpty()) return;
                toolbar = bar;
                // The native close asset has its own opaque backing. Keep its click target
                // and draw the cross directly over a circular lens instead of tinting it.
                if (icons.get(0) instanceof ImageView close) {
                    action(close);
                    if (close.getBackground() instanceof AlbumButton button) button.showClose(close);
                }
                for (int i = 1; i < icons.size(); i++) action(icons.get(i));
            }
            white(toolbar);
        }

        private void styleGrid() {
            for (int index = 0; index < grid.getChildCount(); index++) {
                View tile = grid.getChildAt(index);
                if (tile.getId() != 0x7f0959be) {
                    // The adapter inserts full-width header/footer spacers (layout bdk).
                    if (tile.getWidth() == grid.getWidth() && tile.getTop() <= 0) clear(tile);
                    else if (tile.getBackground() instanceof ColorDrawable color && color.getColor() == 0xff333333)
                        white(tile);
                    continue;
                }
                white(tile);
                View strip = tile.findViewById(0x7f096c8d);
                if (strip == null || strip.getVisibility() != View.VISIBLE) continue;
                if (!(strip.getBackground() instanceof VideoStrip)
                        && tile.findViewById(0x7f094656) instanceof ImageView thumbnail) {
                    DiscoverPageCards.setBackgroundKeepingPadding(strip, new VideoStrip(strip, thumbnail));
                    if (tile.findViewById(0x7f096c8f) instanceof ImageView video) video.setImageTintList(ink);
                }
                if (strip.getBackground() instanceof VideoStrip glass) {
                    glass.sync();
                    if (tile.findViewById(0x7f096c91) instanceof TextView time && time.getTextColors() != ink)
                        time.setTextColor(ink);
                }
            }
        }

        private void releasePreview() {
            previewGlass.release();
            releaseBack();
            pager = null;
        }

        private void releaseBack() {
            if (backTarget != null) backTarget.setTranslationX(backTarget.getTranslationX() - backShift);
            backTarget = null;
            backShift = 0f;
            if (backIcon != null) backIcon.restore();
            backIcon = null;
        }

        private void alignBack() {
            View image = backIcon.view;
            backTarget = image.getParent() instanceof View parent && parent.getId() == 0x7f090158 ? parent : image;
            action(backTarget, true);
            backIcon.apply(0xff24282e);
            if (backTarget.getWidth() == 0 || toolbar.getWidth() == 0) return;
            float density = toolbar.getResources().getDisplayMetrics().density;
            float center = NativeTopBarCards.buttonInset(density) + NativeTopBarCards.buttonDiameter(toolbar, density) / 2f;
            if (toolbar.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL) center = toolbar.getWidth() - center;
            toolbar.getLocationInWindow(headerAt);
            backTarget.getLocationInWindow(backAt);
            int delta = Math.round(center - backTarget.getWidth() / 2f) + headerAt[0] - backAt[0];
            if (delta != 0) {
                backTarget.setTranslationX(backTarget.getTranslationX() + delta);
                backShift += delta;
            }
        }

        private void stylePreviewHeader(View view) {
            if (view instanceof TextView text) {
                if (text.getTextColors() != ink) text.setTextColor(ink);
            } else if (view instanceof ViewGroup group) {
                if (group.getId() == 0x7f09694c && group.findViewById(android.R.id.text1) != null) {
                    int side = Math.round(13 * group.getResources().getDisplayMetrics().density);
                    if (group.getPaddingLeft() != side || group.getPaddingRight() != side)
                        group.setPadding(side, group.getPaddingTop(), side, group.getPaddingBottom());
                    action(group);
                }
                if (group instanceof RelativeLayout && group.findViewById(0x7f095c07) instanceof ImageView check
                        && check.getParent() == group) styleSelection(group);
                for (int i = 0; i < group.getChildCount(); i++) stylePreviewHeader(group.getChildAt(i));
            }
        }

        private void styleSelection(ViewGroup group) {
            if (!(group.findViewById(0x7f095c8c) instanceof TextView label)
                    || !(group.findViewById(0x7f095c07) instanceof ImageView check)) return;
            float density = group.getResources().getDisplayMetrics().density;
            int outer = Math.round(11 * density), inner = Math.round(3 * density);
            if (label.getPaddingStart() != inner || label.getPaddingEnd() != outer)
                label.setPaddingRelative(inner, 0, outer, 0);
            styleCheck(check, outer, inner);
            action(group);
        }

        private static void styleCheck(ImageView check, int start, int end) {
            float density = check.getResources().getDisplayMetrics().density;
            int side = Math.round(18 * density);
            ViewGroup.LayoutParams params = check.getLayoutParams();
            int width = side + start + end;
            if (params.width != width) {
                params.width = width;
                check.setLayoutParams(params);
            }
            int top = Math.max(0, (check.getHeight() - side) / 2);
            int bottom = Math.max(0, check.getHeight() - side - top);
            if (check.getScaleType() != ImageView.ScaleType.FIT_CENTER) check.setScaleType(ImageView.ScaleType.FIT_CENTER);
            if (check.getPaddingStart() == start && check.getPaddingEnd() == end && check.getPaddingTop() == top
                    && check.getPaddingBottom() == bottom && check.getBackground() instanceof InsetDrawable) return;
            check.setPaddingRelative(start, top, end, bottom);
            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(Color.TRANSPARENT);
            circle.setStroke(Math.max(1, Math.round(density)), 0x98616a76);
            DiscoverPageCards.setBackgroundKeepingPadding(check, new InsetDrawable(circle, check.getPaddingLeft(), top,
                    check.getPaddingRight(), bottom));
        }

        private void previewStatus() {
            if (window.getStatusBarColor() != Color.TRANSPARENT) window.setStatusBarColor(Color.TRANSPARENT);
            if (edgeWrapper == null || !edgeWrapper.isAttachedToWindow()) {
                edgeWrapper = decor.findViewById(0x7f09309d);
                headerClip.setEmpty();
            }
            // The edge wrapper repaints its own dark status strip on controls show.
            // Clip only this overlay, never the photo or the native toolbar layout.
            WindowInsets insets = decor.getRootWindowInsets();
            if (edgeWrapper == null || insets == null || pager == null || edgeWrapper.getParent() != decor) return;
            int top = insets.getInsets(WindowInsets.Type.statusBars()).top;
            int bottom = edgeWrapper.getHeight() - insets.getInsets(WindowInsets.Type.navigationBars()).bottom;
            if (headerClip.top != top || headerClip.right != edgeWrapper.getWidth()
                    || headerClip.bottom != bottom) {
                if (edgeWrapper.findViewById(pager.getId()) != null) return;
                headerClip.set(0, top, edgeWrapper.getWidth(), bottom);
                edgeWrapper.setClipBounds(headerClip);
            }
        }

        private void finishHeaderEntry() {
            decor.setTag(HEADER_ENTRY, null);
            if (toolbar != null && headerOffset != 0f && toolbar.getParent() instanceof View container
                    && container.getTranslationY() == headerOffset) container.setTranslationY(0f);
            headerOffset = 0f;
        }

        private void stabilizeHeader() {
            if (decor.getTag(HEADER_ENTRY) != this || toolbar == null
                    || !(toolbar.getParent() instanceof View container) || container.getId() != 0x7f0900d5) return;
            long now = android.os.SystemClock.uptimeMillis();
            if (headerDeadline == 0) headerDeadline = now + 700;
            if (now >= headerDeadline || picker.isFinishing()) {
                finishHeaderEntry();
                return;
            }
            if (container.getVisibility() != View.VISIBLE) container.setVisibility(View.VISIBLE);
            if (container.getAnimation() != null) container.clearAnimation();
            if (toolbar.getAnimation() != null) toolbar.clearAnimation();
            WindowInsets insets = decor.getRootWindowInsets();
            if (insets == null || container.getHeight() <= 0) return;
            int top = insets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top;
            container.getLocationInWindow(headerAt);
            if (headerAt[1] != top) {
                headerOffset = Math.round(container.getTranslationY()) + top - headerAt[1];
                container.setTranslationY(headerOffset);
            }
        }

        private void stylePreview() {
            if (pager == null || !pager.isAttachedToWindow()) {
                releasePreview();
                // Both native preview implementations inflate this pager into a ViewStub.
                pager = decor.findViewById(0x7f0932ed);
            }
            if (toolbar == null || !toolbar.isAttachedToWindow()) {
                releaseBack();
                toolbar = decor.findViewById(0x7f0900d1);
                if (toolbar == null) toolbar = NativeTopBarCards.findTopBar(decor);
            }
            stabilizeHeader();
            boolean headerVisible = toolbar != null && toolbar.isShown() && toolbar.getAlpha() > 0f;
            previewStatus();
            if (toolbar != null && (headerVisible || !headerReady)) {
                transparentHeader();
                stylePreviewHeader(toolbar);
                if (backIcon == null || !backIcon.view.isAttachedToWindow()) {
                    releaseBack();
                    View icon = toolbar.findViewById(0x7f090159);
                    if (icon == null) {
                        var icons = NativeTopBarCards.iconTargets(toolbar);
                        if (!icons.isEmpty()) icon = icons.get(0);
                    }
                    if (icon instanceof ImageView image) {
                        backIcon = new MomentsTopBarCards.Icon(image, false);
                    }
                }
                if (backIcon != null) alignBack();
                if (!headerReady && headerVisible && backIcon != null && toolbar.getHeight() > 0
                        && !toolbar.isLayoutRequested() && toolbar.getParent() instanceof View container
                        && !container.isLayoutRequested()) {
                    View check = toolbar.findViewById(0x7f095c07);
                    View count = toolbar.findViewById(0x7f09694c);
                    headerReady = check != null && check.getWidth() > 0 && !check.isLayoutRequested()
                            && count != null && count.getWidth() > 0 && !count.isLayoutRequested();
                }
            }
            if (footer == null || !footer.isAttachedToWindow()) {
                footer = decor.findViewById(0x7f090a20);
                footerWidth = 0;
            }
            if (footer == null || !footer.isShown()) return;
            clear(footer);
            if (footer.findViewById(0x7f09177c) instanceof ViewGroup row) {
                clear(row);
                View divider = row.getChildAt(0);
                if (divider != null && divider.getClass() == View.class && divider.getHeight() == 1
                        && divider.getWidth() == row.getWidth()) clear(divider);
            }
            clear(footer.findViewById(0x7f095cd7));
            styleButton(0x7f095070, ink);
            styleButton(0x7f096e1a, ink);
            styleButton(SEND, sendInk);
            for (int id : PREVIEW_LABELS) {
                if (footer.findViewById(id) instanceof TextView label && label.getTextColors() != ink)
                    label.setTextColor(ink);
            }
        }

        private void syncButtons(View content) {
            previewGlass.sync(content);
            var iterator = actions.values().iterator();
            while (iterator.hasNext()) {
                AlbumButton action = iterator.next();
                if (action.button.isAttachedToWindow()) {
                    action.sync(previewGlass);
                } else {
                    iterator.remove();
                    action.dispose();
                }
            }
        }

        private static final int[] PREVIEW_LABELS = {0x7f094e76, 0x7f094e75,
                0x7f0932f5, 0x7f0932f6, 0x7f0932f7, 0x7f09507c, 0x7f09463f};

        @Override public boolean onPreDraw() {
            if (previewPage) {
                stylePreview();
                if (footer != null && footer.isShown() && footer.findViewById(0x7f094e8f) instanceof ViewGroup wrapper
                        && wrapper.getChildAt(0) instanceof RelativeLayout raw) {
                    action(raw);
                    if (sizeActions(raw)) return false;
                    alignRaw(raw);
                }
                if (!headerReady && headerWait++ < 3) {
                    decor.postInvalidateOnAnimation();
                    return false;
                }
                if (motion != null) motion.ready(pager, toolbar);
                syncButtons(pager);
                return true;
            }
            styleSheet();
            if (footer == null || !footer.isAttachedToWindow() || rawPanel == null || !rawPanel.isAttachedToWindow()) {
                footer = decor.findViewById(0x7f090303);
                rawPanel = decor.findViewById(0x7f094e81);
                if (footer == null || rawPanel == null) return true;
                footerWidth = 0;
                for (int id : PANELS) clear(decor.findViewById(id));
                for (int id : LABELS) {
                    if (decor.findViewById(id) instanceof TextView text) text.setTextColor(ink);
                }
            }
            clear(footer);
            clear(rawPanel);
            clear(rawPanel.findViewById(0x7f095cd7));
            styleButton(PREVIEW, ink);
            styleButton(SEND, sendInk);
            if (rawPanel.findViewById(RAW) instanceof RelativeLayout raw) {
                action(raw);
                if (sizeActions(raw)) return false;
                alignRaw(raw);
            }
            syncButtons(grid);
            return true;
        }

        private boolean sizeActions(RelativeLayout raw) {
            View row = previewPage ? footer.findViewById(0x7f09177c) : footer;
            if (row == null || row.getHeight() <= 0 || !(row.findViewById(SEND) instanceof TextView send)) return false;
            View edit = row.findViewById(previewPage ? 0x7f095070 : PREVIEW);
            if (previewPage && (edit == null || edit.getVisibility() != View.VISIBLE))
                edit = row.findViewById(0x7f096e1a);
            if (!(edit instanceof TextView preview)) return false;
            if (rawControl == raw && leftAction == preview && footerWidth == footer.getWidth()
                    && actionHeight == row.getHeight()) return false;
            float dp = footer.getResources().getDisplayMetrics().density;
            int inset = Math.round(12 * dp);
            int width = Math.min(Math.round(92 * dp), (footer.getWidth() - 4 * inset) / 3);
            if (width <= 0) return false;
            rawControl = raw;
            leftAction = preview;
            actionHeight = row.getHeight();
            footerWidth = footer.getWidth();
            for (View button : new View[]{preview, raw, send}) {
                ViewGroup.LayoutParams params = button.getLayoutParams();
                params.width = width;
                params.height = row.getHeight();
                if (params instanceof ViewGroup.MarginLayoutParams margins) {
                    margins.setMarginStart(button == preview ? inset : 0);
                    margins.setMarginEnd(button == send ? inset : 0);
                }
                button.setLayoutParams(params);
                button.setPadding(0, 0, 0, 0);
                if (button instanceof TextView label) {
                    label.setGravity(Gravity.CENTER);
                    label.setMaxLines(1);
                    label.setHorizontallyScrolling(false);
                    label.setAutoSizeTextTypeUniformWithConfiguration(11, 16, 1, TypedValue.COMPLEX_UNIT_SP);
                }
            }
            raw.setGravity(Gravity.TOP | Gravity.START);
            if (raw.findViewById(0x7f094e76) instanceof TextView label) {
                label.setIncludeFontPadding(false);
                label.setMaxLines(1);
                label.setPadding(0, 0, 0, 0);
                label.setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.min(16 * dp, label.getTextSize()));
            }
            if (raw.findViewById(0x7f094e72) instanceof ImageView check) {
                int side = Math.round(18 * dp);
                check.setLayoutParams(new RelativeLayout.LayoutParams(side, side));
            }
            if (raw.findViewById(0x7f094e75) instanceof TextView size) {
                size.setIncludeFontPadding(false);
                size.setMaxLines(1);
                size.setGravity(Gravity.CENTER);
                size.setAutoSizeTextTypeUniformWithConfiguration(8, 11, 1, TypedValue.COMPLEX_UNIT_DIP);
                RelativeLayout.LayoutParams params = new RelativeLayout.LayoutParams(width - inset, Math.round(14 * dp));
                params.addRule(RelativeLayout.CENTER_IN_PARENT);
                size.setLayoutParams(params);
            }
            return true;
        }

        private void alignRaw(RelativeLayout raw) {
            if (!raw.isShown() || !(raw.findViewById(0x7f094e72) instanceof ImageView check)
                    || !(raw.findViewById(0x7f094e76) instanceof TextView label)) return;
            styleCheck(check, 0, 0);
            if (!(raw.findViewById(0x7f094e75) instanceof TextView size)) return;
            float dp = raw.getResources().getDisplayMetrics().density;
            boolean twoLines = size.isShown() && !TextUtils.isEmpty(size.getText());
            float centerY = raw.getHeight() / 2f;
            float firstY = centerY - (twoLines ? 7 * dp : 0);
            // Native RelativeLayout includes the variable-length byte count in its
            // horizontal gravity calculation. Center each line independently instead.
            float gap = 4 * dp;
            float left = (raw.getWidth() - check.getWidth() - gap - label.getWidth()) / 2f;
            check.setX(left);
            check.setY(firstY - check.getHeight() / 2f);
            label.setX(left + check.getWidth() + gap);
            label.setY(firstY - label.getHeight() / 2f);
            if (twoLines) {
                size.setX((raw.getWidth() - size.getWidth()) / 2f);
                size.setY(centerY + 10 * dp - size.getHeight() / 2f);
            }
        }

        private void styleButton(int id, ColorStateList colors) {
            if (!(footer.findViewById(id) instanceof TextView text)) return;
            if (text.getTextColors() != colors) text.setTextColor(colors);
            action(text);
        }
    }

    private static final class PreviewGlass {
        private final RenderNode sample = new RenderNode("WeLiquid-album-content");
        private final int[] origin = new int[2];
        private View content;
        private int scrollX, scrollY;
        private boolean dirty;

        void sync(View source) {
            if (content != source) {
                release();
                content = source;
            }
            if (content == null) return;
            content.getLocationInWindow(origin);
            dirty = dirty || !sample.hasDisplayList() || content.isDirty() || content.getWidth() != sample.getWidth()
                    || content.getHeight() != sample.getHeight() || scrollX != content.getScrollX()
                    || scrollY != content.getScrollY();
            scrollX = content.getScrollX();
            scrollY = content.getScrollY();
        }

        boolean draw(RecordingCanvas canvas, int left, int top, int height) {
            if (content == null || !content.isShown() || content.getWidth() <= 0 || content.getHeight() <= 0)
                return false;
            if (dirty || !sample.hasDisplayList()) {
                sample.setPosition(0, 0, content.getWidth(), content.getHeight());
                RecordingCanvas recording = sample.beginRecording();
                try {
                    recording.translate(-scrollX, -scrollY);
                    content.draw(recording);
                } finally {
                    sample.endRecording();
                }
                dirty = false;
            }
            int sourceY = Math.max(0, Math.min(top, content.getHeight() - height));
            canvas.translate(-left, -sourceY);
            canvas.drawRenderNode(sample);
            return true;
        }

        void release() {
            sample.discardDisplayList();
            content = null;
            dirty = false;
        }
    }

    private static final class VideoStrip extends PopupGlassSurface implements View.OnAttachStateChangeListener {
        private final ImageView thumbnail;
        private final Drawable original;
        private Drawable picture;

        VideoStrip(View strip, ImageView thumbnail) {
            super(strip, thumbnail);
            this.thumbnail = thumbnail;
            original = strip.getBackground();
            float dp = strip.getResources().getDisplayMetrics().density;
            material("page_cards");
            configure(false, dp, true);
            minimumOpacity(82);
            shape(Color.WHITE, 8 * dp);
            strip.addOnAttachStateChangeListener(this);
        }

        void sync() {
            if (thumbnail.getDrawable() != picture) {
                picture = thumbnail.getDrawable();
                invalidateBackdrop();
            }
        }

        @Override boolean sourceAvailable(View image, View view) {
            return picture != null && image.isAttachedToWindow();
        }

        @Override public void onViewAttachedToWindow(View view) {}

        @Override public void onViewDetachedFromWindow(View strip) {
            strip.removeOnAttachStateChangeListener(this);
            if (strip.getBackground() == this) DiscoverPageCards.setBackgroundKeepingPadding(strip, original);
            dispose();
        }
    }

    private static final class FolderMenu extends PopupGlassSurface {
        private final ListView list;
        private final View scrim;
        private final Drawable originalScrim, originalList;
        private boolean showing;

        static FolderMenu attach(View album, View grid) {
            View manager = album.findViewById(0x7f0937fe);
            if (grid == null || !(manager instanceof ViewGroup host)
                    || !(host.getChildAt(0) instanceof ViewGroup overlay)
                    || !(overlay.getChildAt(1) instanceof ViewGroup panel)
                    || !(panel.getChildAt(0) instanceof ListView list)) return null;
            return new FolderMenu(list, overlay.getChildAt(0), grid);
        }

        private FolderMenu(ListView list, View scrim, View grid) {
            super(list, grid);
            this.list = list;
            this.scrim = scrim;
            originalScrim = scrim.getBackground();
            originalList = list.getBackground();
            float dp = list.getResources().getDisplayMetrics().density;
            material("message_menu");
            configure(false, dp, true);
            minimumOpacity(91);
            shape(Color.WHITE, 14 * dp);
            scrim.setBackground(null);
            DiscoverPageCards.setBackgroundKeepingPadding(list, this);
        }

        // The grid is a sibling behind ImageFolderMgrView. Sampling the activity would
        // also record the popup and its dim layer into its own glass background.
        @Override boolean sourceAvailable(View grid, View view) {
            return grid.isAttachedToWindow() && grid.isShown();
        }

        @Override boolean record(View grid, RecordingCanvas canvas) {
            canvas.drawColor(Color.WHITE);
            grid.draw(canvas);
            return true;
        }

        void update() {
            if (scrim.getBackground() != null) scrim.setBackground(null);
            if (!list.isShown()) {
                showing = false;
                return;
            }
            if (!showing) invalidateBackdrop();
            showing = true;
            for (int i = 0; i < list.getChildCount(); i++) {
                View row = list.getChildAt(i);
                if (!(row.findViewById(0x7f093187) instanceof TextView title)
                        || !(title.getParent() instanceof View body)) continue;
                if (!(body.getBackground() instanceof FolderRow)) {
                    DiscoverPageCards.setBackgroundKeepingPadding(body, new FolderRow());
                    if (row.findViewById(0x7f09318e) instanceof ViewGroup section) {
                        section.setBackgroundColor(0xeff5f6f8);
                        if (section.getChildAt(0) instanceof TextView text) text.setTextColor(0xff525c68);
                    }
                }
                if (title.getCurrentTextColor() != 0xff24282e) title.setTextColor(0xff24282e);
                if (row.findViewById(0x7f093183) instanceof TextView count
                        && count.getCurrentTextColor() != 0xff69717c) count.setTextColor(0xff69717c);
            }
        }

        @Override void dispose() {
            if (list.getBackground() == this) DiscoverPageCards.setBackgroundKeepingPadding(list, originalList);
            scrim.setBackground(originalScrim);
            super.dispose();
        }
    }

    private static final class FolderRow extends StateListDrawable {
        FolderRow() {
            addState(new int[]{android.R.attr.state_pressed}, new ColorDrawable(0x18212b39));
            addState(new int[]{}, new ColorDrawable(Color.TRANSPARENT));
        }
    }

    private static final class AlbumButton extends PopupGlassSurface {
        private final View button;
        private final boolean send, footerAction, circular, selection;
        private PreviewGlass previewGlass;
        private int sourceX, sourceY, retries;
        private boolean visible;
        private final int[] buttonAt = new int[2];
        private Drawable closeIcon;
        private final float dp;
        private final Rect lens = new Rect();
        private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Drawable background;
        private final ColorStateList tint;

        AlbumButton(View button, boolean previewPage, boolean circular) {
            super(button, button);
            this.button = button;
            this.circular = circular;
            selection = previewPage && (button.getId() == 0x7f09694c || button.findViewById(0x7f095c07) != null);
            send = button.getId() == Controls.SEND;
            footerAction = previewPage || send || button.getId() == Controls.PREVIEW || button.getId() == Controls.RAW;
            background = button.getBackground();
            tint = button.getBackgroundTintList();
            dp = button.getResources().getDisplayMetrics().density;
            material("page_cards");
            configure(false, dp, true);
            if (footerAction) minimumOpacity(previewPage && !send ? 42 : 58);
            edge.setStrokeWidth(dp);
            edge.setStyle(Paint.Style.STROKE);
            edge.setColor(0x24263748);
        }

        void showClose(ImageView view) {
            closeIcon = view.getDrawable();
            view.setImageDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        void sync(PreviewGlass source) {
            if (!footerAction) return;
            if (!button.isShown() || button.getAlpha() <= 0f || button.getBackground() != this) {
                visible = false;
                return;
            }
            if (button.getBackgroundTintList() != null) button.setBackgroundTintList(null);
            button.getLocationInWindow(buttonAt);
            int left = buttonAt[0] - source.origin[0];
            int top = buttonAt[1] - source.origin[1];
            if (!visible || left != sourceX || top != sourceY || previewGlass != source) {
                visible = true;
                sourceX = left;
                sourceY = top;
                previewGlass = source;
                retries = 0;
                invalidateBackdrop();
            } else if ((!send || !button.isEnabled()) && source.dirty && source.content != null && source.content.isShown()) {
                invalidateBackdrop();
            }
        }

        @Override public boolean isStateful() { return true; }
        @Override protected boolean onStateChange(int[] state) { invalidateBackdrop(); return true; }
        @Override boolean sourceAvailable(View root, View view) { return view.isAttachedToWindow(); }

        @Override Rect surfaceBounds() {
            lens.set(getBounds());
            int gap = Math.round(dp);
            if (circular || closeIcon != null) {
                int diameter = circular ? Math.round(NativeTopBarCards.buttonDiameter(button, dp)) : Math.round(34 * dp) - 2 * gap;
                int side = Math.min(Math.min(lens.width(), lens.height()), diameter);
                int left = lens.left + (lens.width() - side) / 2;
                int top = lens.top + (lens.height() - side) / 2;
                lens.set(left, top, left + side, top + side);
            } else {
                int height = Math.round((selection ? 32 : footerAction ? 38 : 42) * dp);
                lens.inset(gap, Math.max(gap, (lens.height() - height) / 2));
            }
            return lens;
        }

        private int color() {
            if (send && button.isEnabled()) return button.isPressed() ? 0xff069d52 : 0xff07c160;
            return button.isPressed() ? 0xffd4dce5 : 0xfff0f3f7;
        }

        @Override boolean record(View root, RecordingCanvas canvas) {
            canvas.drawColor(Color.WHITE);
            if (footerAction && (!send || !button.isEnabled())) {
                if (previewGlass != null && previewGlass.draw(canvas, sourceX, sourceY, button.getHeight())) {
                    retries = 0;
                    return true;
                }
                if (retries++ < 2) invalidateBackdrop();
                return false;
            }
            fill.setColor(color());
            canvas.drawRoundRect(lens.left, lens.top, lens.right, lens.bottom, 21 * dp, 21 * dp, fill);
            return true;
        }

        @Override public void draw(Canvas canvas) {
            shape(color(), 21 * dp);
            super.draw(canvas);
            if (lens.isEmpty()) return;
            canvas.drawRoundRect(lens.left, lens.top, lens.right, lens.bottom, 21 * dp, 21 * dp, edge);
            if (closeIcon != null) {
                float x = lens.exactCenterX(), y = lens.exactCenterY(), half = lens.width() * .21f;
                fill.setColor(0xff24282e);
                fill.setStrokeWidth(1.8f * dp);
                fill.setStrokeCap(Paint.Cap.ROUND);
                canvas.drawLine(x - half, y - half, x + half, y + half, fill);
                canvas.drawLine(x - half, y + half, x + half, y - half, fill);
            }
        }

        @Override void dispose() {
            if (closeIcon != null && button instanceof ImageView image) image.setImageDrawable(closeIcon);
            if (button.getBackground() == this) {
                DiscoverPageCards.setBackgroundKeepingPadding(button, background);
                button.setBackgroundTintList(tint);
            }
            super.dispose();
        }
    }

    private static boolean fromChat(Intent intent) {
        int source = intent.getIntExtra("query_source_type", -1);
        return (source == 3 || source == 12) && !TextUtils.isEmpty(intent.getStringExtra("GalleryUI_ToUser"))
                && intent.getBooleanExtra("animation_push_up_in", false)
                && !intent.getBooleanExtra("preview_image", false) && !intent.getBooleanExtra("isTakePhoto", false);
    }

    private static int sheetHeight(Activity picker) {
        Rect bounds = picker.getWindowManager().getCurrentWindowMetrics().getBounds();
        float density = picker.getResources().getDisplayMetrics().density;
        if (bounds.height() < 520 * density) return WindowManager.LayoutParams.MATCH_PARENT;
        return Math.max(Math.round(320 * density), Math.round(bounds.height() * 0.56f));
    }
}
