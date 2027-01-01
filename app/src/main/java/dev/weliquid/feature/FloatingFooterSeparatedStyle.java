package dev.weliquid.feature;

import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Renders the floating chat input area in separated mode:
 * left circle (voice/keyboard) + input card (editor + microphone + emoji) + right circle (plus/send),
 * plus an independent rounded glass card for the expanded bottom panel.
 */
final class FloatingFooterSeparatedStyle {
    private static final String PANEL = "com.tencent.mm.pluginsdk.ui.chat.ChatFooterBottom";
    private static final String APP_PANEL = "com.tencent.mm.pluginsdk.ui.chat.AppPanel";
    private static final String SMILEY_PANEL = "com.tencent.mm.view.SmileyPanel";
    private static final int SPEECH_ACTION = 0x7f0910a3;
    private static final int SPEECH_ICON = 0x7f0962c3;
    private static final int PLUS_ACTION = 0x7f090f3c;
    private static final int VOICE_ACTION = 0x7f091047;

    private final SeparatedDrawable drawable;
    private final FloatingButtonPress.Group press = new FloatingButtonPress.Group();
    private final Map<View, Drawable> clearedBackgrounds = new IdentityHashMap<>();
    private final Map<View, Drawable> clearedReplacements = new IdentityHashMap<>();
    private final Map<View, Integer> hiddenDividers = new IdentityHashMap<>();
    private final Map<ViewGroup, boolean[]> unclippedGroups = new IdentityHashMap<>();
    private final Rect tmpRect = new Rect();
    private final EditorPadding editorPadding = new EditorPadding();
    private final ActionOffset emojiOffset = new ActionOffset();
    private final ActionOffset speechOffset = new ActionOffset();
    private final List<Slot> visibleSlots = new ArrayList<>(6);
    private SendButtonStyle sendButton;
    private ActionIconDrawable plusIcon, voiceIcon;

    private WeakReference<View> styledPanelRef = new WeakReference<>(null);
    private ViewGroup.MarginLayoutParams panelParams;
    private boolean panelMarginOwned, panelBottomMarginOwned;
    private int panelBaseTopMargin, panelAppliedTopMargin;
    private int panelBaseBottomMargin, panelAppliedBottomMargin;
    private boolean panelOutlineOwned, panelOriginalClip;
    private float panelOriginalElevation;
    private ViewOutlineProvider panelOriginalOutline;
    private Drawable panelOriginalBackground, panelOwnedBackground;
    private ViewOutlineProvider panelRoundedOutline;
    private float panelOutlineRadius;
    private int panelSurfaceColor;

    FloatingFooterSeparatedStyle(View footer) {
        this.drawable = new SeparatedDrawable(footer, press);
    }

    Drawable drawable() {
        return drawable;
    }

    ChatGlassSurface glass() { return drawable.glass; }

    RectF editorBounds() { return drawable.centerRect; }

    void beforeMeasure() {
        // The host animates the text button's width on every frame. Normalize the
        // shared slot before the row measures, so neither the editor nor emoji
        // moves for a frame before the next preDraw can correct the geometry.
        if (sendButton != null) sendButton.matchIconSlot();
    }

    boolean apply(View footer, View panel, boolean panelOpen, ChatFooterOverlay overlay,
                  int cornerDp, int componentGapDp, int elevationDp, int glassMode, int glassBlurDp) {
        if (!(footer instanceof ViewGroup) || footer.getWidth() <= 0 || footer.getHeight() <= 0) {
            return false;
        }
        ViewGroup footerGroup = (ViewGroup) footer;
        Parts parts = findParts(footerGroup, panel);
        if (parts == null || parts.center == null || (parts.left == null && parts.right == null)) {
            return false;
        }

        float density = footer.getResources().getDisplayMetrics().density;
        if (density <= 0f) density = 1f;
        boolean dark = SettingsTheme.isDark(footer.getContext());
        int cardColor = dark ? 0xFF252825 : 0xFFF7F7F7;

        int footerWidth = footer.getWidth();
        int visibleLimit = overlay != null && overlay.applied != null
                ? Math.max(overlay.applied.card, overlay.visibleHeight())
                : footer.getHeight();
        visibleLimit = Math.max(0, visibleLimit);

        boundsInFooter(footerGroup, parts.row, tmpRect);
        RectF rowRect = new RectF(tmpRect.left, tmpRect.top, tmpRect.right, tmpRect.bottom);
        boundsInFooter(footerGroup, parts.center, tmpRect);
        RectF centerRect = new RectF(tmpRect.left, tmpRect.top, tmpRect.right, tmpRect.bottom);

        boolean hasLeft = parts.left != null;
        boolean hasRight = parts.right != null;
        TextView send = findSendAction(parts.right, 0);
        if (sendButton != null && sendButton.view != send) {
            sendButton.restore();
            sendButton = null;
        }
        if (send != null) {
            if (sendButton == null) sendButton = new SendButtonStyle(send, density);
            sendButton.apply();
        }
        boolean rightIsNativeText = hasRight && isOpaqueTextButton(parts.right);
        // Measure the visible icons. Their wrappers can span the entire multiline row.
        float leftX = 0f, rightX = footerWidth, actionY = 0f;
        if (hasLeft) {
            iconBounds(footerGroup, parts.left);
            leftX = (tmpRect.left + tmpRect.right) / 2f;
            actionY = (tmpRect.top + tmpRect.bottom) / 2f;
        }
        if (hasRight) {
            if (send != null && send.isShown()) boundsInFooter(footerGroup, send, tmpRect);
            else iconBounds(footerGroup, parts.right);
            rightX = (tmpRect.left + tmpRect.right) / 2f;
            actionY = Math.max(actionY, (tmpRect.top + tmpRect.bottom) / 2f);
        }
        float edgeRoom = Math.min(hasLeft ? leftX : footerWidth, hasRight ? footerWidth - rightX : footerWidth);
        float diameter = Math.min(48f * density, Math.max(38f * density, 2f * edgeRoom));
        // Leave room for text, the leading corner and the microphone before the emoji.
        // Between the outside icon centers we need two half-circles and one emoji radius.
        float contentWidth = (64f + 18f + 34f + 14f + 4f) * density;
        if (parts.emoji != null && hasLeft) {
            float available = rightX - leftX - contentWidth - 4f * density;
            diameter = Math.min(diameter, Math.max(38f * density, available / 1.5f));
        }
        float rowSpace = Math.min(rowRect.height(), visibleLimit - Math.max(0f, rowRect.top));
        diameter = Math.min(diameter, Math.min(rowSpace, footerWidth * .28f));
        if (diameter <= 1f) return false;
        float pillBottom = clamp(actionY + diameter / 2f, Math.max(0f, rowRect.top) + diameter, visibleLimit);
        float pillTop = pillBottom - diameter;
        RectF leftPill = new RectF();
        if (hasLeft) {
            float left = clamp(leftX - diameter / 2f, 0f, footerWidth - diameter);
            leftPill.set(left, pillTop, left + diameter, pillBottom);
        }
        RectF rightPill = new RectF();
        if (hasRight) {
            float left = clamp(rightX - diameter / 2f, 0f, footerWidth - diameter);
            rightPill.set(left, pillTop, left + diameter, pillBottom);
        }

        float requestedGap = componentGapDp * density;
        float centerLeft = leftPill.isEmpty() ? 0f : leftPill.right + requestedGap;
        float centerRight = hasRight ? rightPill.left - requestedGap : footerWidth;
        float minCenter = parts.emoji == null ? 8f * density : diameter / 2f + contentWidth;
        if (centerRight < centerLeft + minCenter) {
            float fallbackGap = Math.min(requestedGap, 2f * density);
            centerLeft = leftPill.isEmpty() ? 0f : leftPill.right + fallbackGap;
            centerRight = hasRight ? rightPill.left - fallbackGap : footerWidth;
        }
        if (centerRight <= centerLeft + (parts.emoji == null ? 4f * density : diameter)) {
            return false;
        }

        float centerTop = pillTop;
        if (centerRect.height() > diameter + 6f * density && centerRect.top < pillTop) {
            centerTop = Math.max(rowRect.top, centerRect.top - 4f * density);
        }
        RectF centerPill = new RectF(centerLeft, centerTop, centerRight, pillBottom);

        float emojiX = centerRight - diameter / 2f;
        float emojiY = pillBottom - diameter / 2f;
        placeEmoji(footerGroup, parts.emoji, emojiX, emojiY);
        plusIcon = styleAction(parts.right, PLUS_ACTION, plusIcon, dark);
        // In hold-to-talk mode the same ImageView switches to the native keyboard icon.
        View voiceSlot = parts.editor != null && parts.editor.isShown() ? parts.left : null;
        voiceIcon = styleAction(voiceSlot, VOICE_ACTION, voiceIcon, dark);
        clearInputDecorations(footerGroup, parts, rightIsNativeText, density);
        fitEditor(footerGroup, parts, centerPill, Math.min(cornerDp * density, diameter / 2f), emojiX, density);
        unclipTree(footerGroup);

        boolean panelInsideFooter = panel != null && isDescendant(footerGroup, panel);
        RectF panelPill = new RectF();
        float verticalGap = Math.max(componentGapDp * density, 6f * density);
        if (panelOpen && panel != null && panel.isShown()) {
            syncExpandedPanel(footerGroup, panel, panelInsideFooter,
                    Math.round(verticalGap), Math.round(centerPill.bottom), cornerDp * density,
                    elevationDp * density, cardColor, dark, glassMode, glassBlurDp);
            if (panelInsideFooter && panel.getHeight() > 0) {
                boundsInFooter(footerGroup, panel, tmpRect);
                float pTop = Math.max(centerPill.bottom + Math.min(verticalGap, 2f * density), tmpRect.top);
                float pBottom = overlay != null && overlay.applied != null
                        ? visibleLimit : Math.min(visibleLimit, tmpRect.bottom);
                if (pBottom > pTop + 4f * density) {
                    panelPill.set(0f, pTop, footerWidth, pBottom);
                }
            }
        } else {
            restorePanelGeometry();
        }

        boolean animatePress = footer.isAttachedToWindow() && footer.isShown();
        Set<View> activePressTargets = new HashSet<>();
        if (animatePress && !leftPill.isEmpty()) {
            View clickable = press.bindHostCircle(footer, parts.left, leftPill.centerX(),
                    leftPill.centerY(), leftPill.height() / 2f, dark, footer::invalidate);
            if (clickable != null) activePressTargets.add(clickable);
        }
        if (animatePress && hasRight) {
            float radius = diameter / 2f;
            if (parts.emoji != null) {
                View clickable = press.bindHostCircle(footer, parts.emoji, emojiX, emojiY,
                        Math.min(radius, 19f * density), dark, footer::invalidate);
                if (clickable != null) activePressTargets.add(clickable);
            }
            if (!rightIsNativeText && (send == null || !send.isShown())) {
                View clickable = press.bindHostCircle(footer, parts.right, rightPill.centerX(),
                        rightPill.centerY(), radius, dark, footer::invalidate);
                if (clickable != null) activePressTargets.add(clickable);
            }
        }
        if (animatePress && send != null && send.isShown()) {
            boundsInFooter(footerGroup, send, tmpRect);
            float cx = (tmpRect.left + tmpRect.right) / 2f;
            float cy = (tmpRect.top + tmpRect.bottom) / 2f;
            float radius = Math.min(32f * density, Math.min(tmpRect.width(), tmpRect.height())) / 2f;
            View clickable = press.bind(footer, send, new RectF(cx - radius, cy - radius,
                    cx + radius, cy + radius), radius, dark, footer::invalidate);
            if (clickable != null) activePressTargets.add(clickable);
        }
        press.prune(activePressTargets);

        float centerRadius = Math.min(cornerDp * density, centerPill.height() / 2f);
        float panelRadius = panelPill.isEmpty() ? 0f : Math.min(cornerDp * density, panelPill.height() / 2f);
        drawable.update(
                leftPill, hasLeft ? parts.left : null,
                centerPill, centerRadius,
                rightPill, parts.right,
                rightPill.height() / 2f,
                panelPill, panelRadius,
                cardColor, density, dark, glassMode, glassBlurDp, elevationDp
        );

        if (footer.getBackground() != drawable) {
            footer.setBackground(drawable);
        }
        if (footer.getOutlineProvider() != null) footer.setOutlineProvider(null);
        if (footer.getClipToOutline()) footer.setClipToOutline(false);
        if (footer.getElevation() != 0f) footer.setElevation(0f);
        return true;
    }

    void restore(View footer) {
        press.clear();
        emojiOffset.restore();
        speechOffset.restore();
        if (plusIcon != null) { plusIcon.restore(); plusIcon = null; }
        if (voiceIcon != null) { voiceIcon.restore(); voiceIcon = null; }
        if (sendButton != null) { sendButton.restore(); sendButton = null; }
        drawable.stop();
        restorePanelGeometry();
        for (Map.Entry<View, Drawable> entry : clearedBackgrounds.entrySet()) {
            View target = entry.getKey();
            if (target != null && target.getBackground() == clearedReplacements.get(target)) {
                target.setBackground(entry.getValue());
            }
        }
        clearedBackgrounds.clear();
        clearedReplacements.clear();
        editorPadding.restore();
        for (Map.Entry<View, Integer> entry : hiddenDividers.entrySet()) {
            View divider = entry.getKey();
            if (divider != null && divider.getVisibility() == View.GONE) {
                divider.setVisibility(entry.getValue());
            }
        }
        hiddenDividers.clear();
        for (Map.Entry<ViewGroup, boolean[]> entry : unclippedGroups.entrySet()) {
            ViewGroup group = entry.getKey();
            boolean[] flags = entry.getValue();
            if (group != null && flags != null) {
                group.setClipChildren(flags[0]);
                group.setClipToPadding(flags[1]);
            }
        }
        unclippedGroups.clear();
        if (footer != null && footer.getBackground() == drawable) {
            footer.setBackground(null);
        }
    }

    private void syncExpandedPanel(ViewGroup footer, View panel, boolean insideFooter,
                                   int gapPx, int pillBottomPx, float cornerPx, float elevationPx,
                                   int cardColor, boolean dark, int glassMode, int glassBlurDp) {
        glassMode = ChatGlassSurface.mode("chat_panels");
        glassBlurDp = ChatGlassSurface.blurRadiusDp("chat_panels", glassMode);
        if (styledPanelRef.get() != panel) {
            restorePanelGeometry();
            styledPanelRef = new WeakReference<>(panel);
        }
        if (panel.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) panel.getLayoutParams();
            if (panelParams != lp) {
                panelParams = lp;
                panelBaseTopMargin = lp.topMargin;
                panelBaseBottomMargin = lp.bottomMargin;
                panelMarginOwned = false;
                panelBottomMarginOwned = false;
            }
            if (insideFooter) {
                if (panelBottomMarginOwned && lp.bottomMargin == panelAppliedBottomMargin) {
                    lp.bottomMargin = panelBaseBottomMargin;
                }
                panelBottomMarginOwned = false;
                int desiredTop = panelBaseTopMargin + gapPx;
                if (lp.topMargin != desiredTop && !panelMarginOwned) {
                    panelBaseTopMargin = lp.topMargin;
                    desiredTop = panelBaseTopMargin + gapPx;
                }
                panelAppliedTopMargin = desiredTop;
                panelMarginOwned = true;
                if (lp.topMargin != desiredTop) {
                    lp.topMargin = desiredTop;
                    panel.setLayoutParams(lp);
                }
            } else {
                if (panelMarginOwned && lp.topMargin == panelAppliedTopMargin) {
                    lp.topMargin = panelBaseTopMargin;
                }
                panelMarginOwned = false;
                int desiredBottom = panelBaseBottomMargin + gapPx;
                if (lp.bottomMargin != desiredBottom && !panelBottomMarginOwned) {
                    panelBaseBottomMargin = lp.bottomMargin;
                    desiredBottom = panelBaseBottomMargin + gapPx;
                }
                panelAppliedBottomMargin = desiredBottom;
                panelBottomMarginOwned = true;
                if (lp.bottomMargin != desiredBottom) {
                    lp.bottomMargin = desiredBottom;
                    panel.setLayoutParams(lp);
                }
            }
        }

        if (!panelOutlineOwned) {
            panelOriginalOutline = panel.getOutlineProvider();
            panelOriginalClip = panel.getClipToOutline();
            panelOriginalElevation = panel.getElevation();
            panelOutlineOwned = true;
        }
        float effectiveRadius = panel.getHeight() > 0 ? Math.min(cornerPx, panel.getHeight() / 2f) : cornerPx;
        if (panelRoundedOutline == null || Math.abs(panelOutlineRadius - effectiveRadius) > 0.5f) {
            panelOutlineRadius = effectiveRadius;
            final float r = effectiveRadius;
            panelRoundedOutline = new ViewOutlineProvider() {
                @Override public void getOutline(View view, Outline outline) {
                    if (view.getWidth() > 0 && view.getHeight() > 0) {
                        outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
                    } else {
                        outline.setEmpty();
                    }
                }
            };
            panel.invalidateOutline();
        }
        if (panel.getOutlineProvider() != panelRoundedOutline) {
            panel.setOutlineProvider(panelRoundedOutline);
        }
        if (!panel.getClipToOutline()) panel.setClipToOutline(true);

        if (!insideFooter) {
            if (panelOriginalBackground == null && panel.getBackground() != panelOwnedBackground) {
                panelOriginalBackground = panel.getBackground();
            }
            float density = footer.getResources().getDisplayMetrics().density;
            if (density <= 0f) density = 1f;
            if (glassMode != ChatGlassSurface.PLAIN) {
                if (!(panelOwnedBackground instanceof ChatGlassSurface)) {
                    panelOwnedBackground = new ChatGlassSurface(panel).material("chat_panels");
                    panelSurfaceColor = 0;
                }
                ((ChatGlassSurface) panelOwnedBackground).configure(cardColor, effectiveRadius, density, dark, glassMode, glassBlurDp);
            } else {
                if (panelOwnedBackground instanceof ChatGlassSurface) {
                    ((ChatGlassSurface) panelOwnedBackground).stop();
                    panelOwnedBackground = null;
                }
                if (!(panelOwnedBackground instanceof GradientDrawable)) {
                    panelOwnedBackground = new GradientDrawable();
                    panelSurfaceColor = 0;
                }
                GradientDrawable gd = (GradientDrawable) panelOwnedBackground;
                if (panelSurfaceColor != cardColor) {
                    gd.setColor(cardColor);
                    panelSurfaceColor = cardColor;
                }
                gd.setCornerRadius(effectiveRadius);
            }
            if (panel.getBackground() != panelOwnedBackground) {
                panel.setBackground(panelOwnedBackground);
            }
            if (panel.getElevation() != elevationPx) panel.setElevation(elevationPx);
        } else {
            restoreAbovePanelSurface(panel);
        }
    }

    private void restoreAbovePanelSurface(View panel) {
        if (panel == null) return;
        if (panelOwnedBackground instanceof ChatGlassSurface) {
            ((ChatGlassSurface) panelOwnedBackground).stop();
        }
        if (panelOwnedBackground != null && panel.getBackground() == panelOwnedBackground) {
            panel.setBackground(panelOriginalBackground);
        }
        panelOwnedBackground = null;
        panelOriginalBackground = null;
        panelSurfaceColor = 0;
    }

    private void restorePanelGeometry() {
        View panel = styledPanelRef.get();
        if (panel != null) {
            if (panelParams != null && panel.getLayoutParams() == panelParams) {
                boolean changed = false;
                if (panelMarginOwned && panelParams.topMargin == panelAppliedTopMargin) {
                    panelParams.topMargin = panelBaseTopMargin;
                    changed = true;
                }
                if (panelBottomMarginOwned && panelParams.bottomMargin == panelAppliedBottomMargin) {
                    panelParams.bottomMargin = panelBaseBottomMargin;
                    changed = true;
                }
                if (changed) panel.setLayoutParams(panelParams);
            }
            if (panelOutlineOwned && panel.getOutlineProvider() == panelRoundedOutline) {
                panel.setOutlineProvider(panelOriginalOutline);
                panel.setClipToOutline(panelOriginalClip);
                panel.setElevation(panelOriginalElevation);
                panel.invalidateOutline();
            }
            restoreAbovePanelSurface(panel);
        } else if (panelOwnedBackground instanceof ChatGlassSurface) {
            ((ChatGlassSurface) panelOwnedBackground).stop();
            panelOwnedBackground = null;
        }
        styledPanelRef.clear();
        panelParams = null;
        panelMarginOwned = false;
        panelBottomMarginOwned = false;
        panelOutlineOwned = false;
        panelRoundedOutline = null;
        panelOriginalOutline = null;
    }

    private void unclipTree(ViewGroup footer) {
        saveClip(footer);
        if (footer.getParent() instanceof ViewGroup) {
            saveClip((ViewGroup) footer.getParent());
        }
    }

    private void saveClip(ViewGroup group) {
        if (group == null) return;
        if (!unclippedGroups.containsKey(group)) {
            unclippedGroups.put(group, new boolean[]{group.getClipChildren(), group.getClipToPadding()});
        }
        if (group.getClipChildren()) group.setClipChildren(false);
        if (group.getClipToPadding()) group.setClipToPadding(false);
    }

    private void clearInputDecorations(ViewGroup footer, Parts parts, boolean rightIsNativeText, float density) {
        // Clear opaque ancestors from footer down to row, and inside row's non-send input containers.
        for (View current = parts.row; current != null && current != footer;
             current = current.getParent() instanceof View ? (View) current.getParent() : null) {
            clearOpaqueBackground(current);
            if (current instanceof ViewGroup) {
                hideThinHorizontalDividers((ViewGroup) current, footer.getWidth(), density);
            }
        }
        hideThinHorizontalDividers(footer, footer.getWidth(), density);

        clearSubtreeBackgrounds(parts.center, 0);
        if (parts.emoji != null) clearSubtreeBackgrounds(parts.emoji, 0);
        if (parts.left != null) clearButtonWrapperBackgrounds(parts.left, 0);
        if (parts.right != null && !rightIsNativeText) clearButtonWrapperBackgrounds(parts.right, 0);
    }

    private void clearSubtreeBackgrounds(View node, int depth) {
        if (node == null || depth > 5 || !node.isShown() || isPanelType(node)) return;
        if (!(node instanceof ImageView)) {
            clearOpaqueBackground(node);
        }
        if (node instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) node;
            for (int i = 0; i < group.getChildCount(); i++) {
                clearSubtreeBackgrounds(group.getChildAt(i), depth + 1);
            }
        }
    }

    private void clearButtonWrapperBackgrounds(View node, int depth) {
        if (node == null || depth > 3 || !node.isShown() || isPanelType(node)) return;
        if (!(node instanceof ImageView) && !(node instanceof TextView)) {
            clearOpaqueBackground(node);
        }
        if (node instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) node;
            for (int i = 0; i < group.getChildCount(); i++) {
                clearButtonWrapperBackgrounds(group.getChildAt(i), depth + 1);
            }
        }
    }

    private void clearOpaqueBackground(View view) {
        if (view == null || isPanelType(view)) return;
        Drawable bg = view.getBackground();
        if (bg == null || bg instanceof ChatGlassSurface || bg == drawable) return;
        if (bg == clearedReplacements.get(view)) return;
        if (bg instanceof ColorDrawable && Color.alpha(((ColorDrawable) bg).getColor()) == 0) return;
        clearedBackgrounds.put(view, bg);
        ColorDrawable replacement = new ColorDrawable(0);
        clearedReplacements.put(view, replacement);
        view.setBackground(replacement);
    }

    private void hideThinHorizontalDividers(ViewGroup group, int footerWidth, float density) {
        int maxH = Math.max(2, Math.round(2f * density));
        int minW = Math.round(footerWidth * 0.5f);
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child == null || isPanelType(child) || child instanceof HorizontalScrollView
                    || child instanceof EditText || child instanceof ImageView || child instanceof TextView) {
                continue;
            }
            if (child.getVisibility() == View.VISIBLE && child.getHeight() > 0 && child.getHeight() <= maxH
                    && child.getWidth() >= minW) {
                hiddenDividers.put(child, child.getVisibility());
                child.setVisibility(View.GONE);
            }
        }
    }

    private void iconBounds(ViewGroup footer, View target) {
        ImageView icon = findVisibleIcon(target, 0);
        if (icon == null || icon.getWidth() <= 0 || icon.getHeight() <= 0) {
            boundsInFooter(footer, target, tmpRect);
            return;
        }
        boundsInFooter(footer, icon, tmpRect);
        tmpRect.left += icon.getPaddingLeft();
        tmpRect.right -= icon.getPaddingRight();
        tmpRect.top += icon.getPaddingTop();
        tmpRect.bottom -= icon.getPaddingBottom();
    }

    private Parts findParts(ViewGroup footer, View panel) {
        View anchor = ChatFooterOverlay.input(footer);
        if (anchor == null || !anchor.isShown()) {
            View hold = findVisibleHoldToTalk(footer, 0);
            if (hold != null) anchor = hold;
        }
        if (anchor == null) return null;

        Parts fallback = null;
        for (View current = anchor.getParent() instanceof View ? (View) anchor.getParent() : null;
             current != null && current != footer;
             current = current.getParent() instanceof View ? (View) current.getParent() : null) {
            if (!(current instanceof ViewGroup) || isPanelType(current) || current == panel) continue;
            ViewGroup row = (ViewGroup) current;
            if (row instanceof LinearLayout && ((LinearLayout) row).getOrientation() == LinearLayout.VERTICAL) {
                continue;
            }
            Parts parts = classifyRow(footer, row, panel, anchor);
            if (parts != null) {
                if (parts.left != null && parts.right != null) return parts;
                if (fallback == null) fallback = parts;
            }
        }
        return fallback;
    }

    private Parts classifyRow(ViewGroup footer, ViewGroup row, View panel, View anchor) {
        visibleSlots.clear();
        for (int i = 0; i < row.getChildCount(); i++) {
            View child = row.getChildAt(i);
            if (child == null || !child.isShown() || child == panel || isPanelType(child)
                    || child instanceof HorizontalScrollView) {
                continue;
            }
            if (child.getWidth() <= 0 || child.getHeight() <= 0) continue;
            boundsInFooter(footer, child, tmpRect);
            if (tmpRect.width() <= 0 || tmpRect.height() <= 0) continue;
            visibleSlots.add(new Slot(child, new RectF(tmpRect.left, tmpRect.top, tmpRect.right, tmpRect.bottom)));
        }
        if (visibleSlots.size() < 2) return null;
        visibleSlots.sort(Comparator.comparingDouble(s -> s.rect.centerX()));
        // An editor can contain an overlapping speech-input action. Only sibling
        // columns in the outer input row define the three floating sections.
        for (int i = 1; i < visibleSlots.size(); i++) {
            RectF previous = visibleSlots.get(i - 1).rect;
            RectF next = visibleSlots.get(i).rect;
            if (previous.right > next.left || previous.bottom <= next.top || next.bottom <= previous.top) {
                return null;
            }
        }

        int centerIdx = -1;
        for (int i = 0; i < visibleSlots.size(); i++) {
            if (isDescendant(visibleSlots.get(i).view, anchor) || visibleSlots.get(i).view == anchor) {
                centerIdx = i;
                break;
            }
        }
        if (centerIdx < 0) return null;

        // Require horizontal separation (distinct non-overlapping columns, not a stacked container).
        Slot center = visibleSlots.get(centerIdx);
        View left = centerIdx > 0 ? visibleSlots.get(0).view : null;
        if (left != null && visibleSlots.get(0).rect.centerX() >= center.rect.centerX() - 4f) {
            left = null;
        }

        int lastIdx = visibleSlots.size() - 1;
        View right = lastIdx > centerIdx ? visibleSlots.get(lastIdx).view : null;
        if (right != null && visibleSlots.get(lastIdx).rect.centerX() <= center.rect.centerX() + 4f) {
            right = null;
        }
        if (left == null && right == null) return null;

        View emoji = null;
        if (right != null && lastIdx - centerIdx >= 2) {
            // Keep the native sibling and its click listener, even though it sits on the editor glass.
            emoji = visibleSlots.get(centerIdx + 1).view;
        }
        return new Parts(row, left, center.view, emoji, right, anchor instanceof EditText edit ? edit : null);
    }

    private void placeEmoji(ViewGroup footer, View emoji, float x, float y) {
        if (emoji == null) {
            emojiOffset.restore();
            return;
        }
        iconBounds(footer, emoji);
        float cx = (tmpRect.left + tmpRect.right) / 2f;
        float cy = (tmpRect.top + tmpRect.bottom) / 2f;
        emojiOffset.apply(emoji, x - cx, y - cy);
    }

    // Layout coordinates exclude translations. Move the whole native target with its icon,
    // without changing row measurements or accumulating offsets across pre-draw passes.
    private static final class ActionOffset {
        private View view;
        private float baseX, baseY, appliedX, appliedY;

        void apply(View target, float dx, float dy) {
            if (view != target) {
                restore();
                view = target;
                baseX = target.getTranslationX();
                baseY = target.getTranslationY();
            } else {
                if (view.getTranslationX() != appliedX) baseX = view.getTranslationX();
                if (view.getTranslationY() != appliedY) baseY = view.getTranslationY();
            }
            appliedX = baseX + dx;
            appliedY = baseY + dy;
            if (view.getTranslationX() != appliedX) view.setTranslationX(appliedX);
            if (view.getTranslationY() != appliedY) view.setTranslationY(appliedY);
        }

        void restore() {
            if (view == null) return;
            if (view.getTranslationX() == appliedX && appliedX != baseX) view.setTranslationX(baseX);
            if (view.getTranslationY() == appliedY && appliedY != baseY) view.setTranslationY(baseY);
            view = null;
        }
    }

    private void fitEditor(ViewGroup footer, Parts parts, RectF pill, float radius, float emojiX, float density) {
        EditText edit = parts.editor;
        if (edit == null || !edit.isShown() || edit.getWidth() <= 0) {
            editorPadding.restore();
            speechOffset.restore();
            return;
        }
        // The editor sits inside several native wrappers. Count their existing
        // space, and use the single-line radius so wrapping never changes the inset.
        boundsInFooter(footer, edit, tmpRect);
        int left = tmpRect.left, right = tmpRect.right;
        float inset = Math.min(18f * density, 8f * density + .4f * radius);
        int requiredLeft = Math.round(pill.left + inset) - left;
        int requiredRight = right - Math.round(pill.right - inset);
        int gap = Math.round(4 * density);
        if (parts.emoji != null) {
            int emojiStart = Math.round(emojiX - Math.min(24f * density, parts.emoji.getWidth() / 2f));
            requiredRight = Math.max(requiredRight, right - emojiStart + gap);
        }
        View speech = parts.center.findViewById(SPEECH_ACTION);
        if (speech != null && speech.isShown() && speech.getWidth() > 0) {
            boundsInFooter(footer, speech, tmpRect);
            int middle = (left + right) / 2;
            if (tmpRect.left >= middle) {
                // The speech wrapper also contains a wide decorative fade. Space the actual icons.
                View mic = speech.findViewById(SPEECH_ICON);
                if (mic != null && mic.isShown() && mic.getWidth() > 0) boundsInFooter(footer, mic, tmpRect);
                float dx = parts.emoji == null ? 0f : Math.min(0f,
                        emojiX - 34f * density - (tmpRect.left + tmpRect.right) / 2f);
                speechOffset.apply(speech, dx, 0f);
                requiredRight = Math.max(requiredRight, right - tmpRect.left - Math.round(dx) + gap);
            } else {
                speechOffset.restore();
                if (tmpRect.right <= middle) requiredLeft = Math.max(requiredLeft, tmpRect.right - left + gap);
            }
        } else {
            speechOffset.restore();
        }
        editorPadding.apply(edit, requiredLeft, requiredRight, density);
    }

    private static final class EditorPadding {
        private EditText view;
        private int baseLeft, baseRight, appliedLeft, appliedRight;

        void apply(EditText edit, int left, int right, float density) {
            if (edit != view) {
                restore();
                view = edit;
                appliedLeft = appliedRight = -1;
            }
            if (view.getPaddingLeft() != appliedLeft) baseLeft = view.getPaddingLeft();
            if (view.getPaddingRight() != appliedRight) baseRight = view.getPaddingRight();
            int nativeLeft = baseLeft + view.getCompoundPaddingLeft() - view.getPaddingLeft();
            int nativeRight = baseRight + view.getCompoundPaddingRight() - view.getPaddingRight();
            int extraLeft = Math.max(0, left - nativeLeft);
            int extraRight = Math.max(0, right - nativeRight);
            // On narrow split screens preserve room for typing before adding cosmetic padding.
            int budget = Math.max(0, view.getWidth() - nativeLeft - nativeRight - Math.round(64 * density));
            if (extraLeft + extraRight > budget) {
                // Trailing actions can overlap the native editor. Trim the cosmetic inset first.
                extraRight = Math.min(extraRight, budget);
                extraLeft = budget - extraRight;
            }
            appliedLeft = baseLeft + extraLeft;
            appliedRight = baseRight + extraRight;
            write(appliedLeft, appliedRight);
        }

        void restore() {
            if (view == null) return;
            write(view.getPaddingLeft() == appliedLeft ? baseLeft : view.getPaddingLeft(),
                    view.getPaddingRight() == appliedRight ? baseRight : view.getPaddingRight());
            view = null;
        }

        private void write(int left, int right) {
            if (left == view.getPaddingLeft() && right == view.getPaddingRight()) return;
            int top = view.getPaddingTop(), bottom = view.getPaddingBottom();
            if (view.isPaddingRelative()) {
                boolean rtl = view.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
                view.setPaddingRelative(rtl ? right : left, top, rtl ? left : right, bottom);
            } else view.setPadding(left, top, right, bottom);
        }
    }

    private static void boundsInFooter(ViewGroup footer, View child, Rect out) {
        // Layout coordinates already exclude the press scale. Only window
        // coordinates need pivot compensation in FloatingButtonPress.bind.
        child.getDrawingRect(out);
        footer.offsetDescendantRectToMyCoords(child, out);
    }

    private static View findVisibleHoldToTalk(View view, int depth) {
        if (view == null || depth > 8 || !view.isShown() || isPanelType(view)) return null;
        if (view instanceof TextView) {
            CharSequence text = ((TextView) view).getText();
            if (text != null) {
                String s = text.toString();
                if (s.contains("说话") || s.contains("說話") || s.contains("Talk")) return view;
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findVisibleHoldToTalk(group.getChildAt(i), depth + 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static ImageView findVisibleIcon(View view, int depth) {
        if (view == null || depth > 4 || !view.isShown()) return null;
        if (view instanceof ImageView && ((ImageView) view).getDrawable() != null) {
            return (ImageView) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                ImageView found = findVisibleIcon(group.getChildAt(i), depth + 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static boolean isTextAction(View view) {
        return findTextAction(view, 0) != null;
    }

    private static TextView findSendAction(View view, int depth) {
        if (view == null || depth > 5) return null;
        if (view instanceof TextView && view.isClickable()) {
            CharSequence text = ((TextView) view).getText();
            if (text != null && text.toString().trim().length() > 0) return (TextView) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = findSendAction(group.getChildAt(i), depth + 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static TextView findTextAction(View view, int depth) {
        if (view == null || depth > 5 || !view.isShown()) return null;
        if (view instanceof TextView) {
            CharSequence text = ((TextView) view).getText();
            return text != null && text.toString().trim().length() > 0 ? (TextView) view : null;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = findTextAction(group.getChildAt(i), depth + 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static boolean isOpaqueTextButton(View view) {
        if (!isTextAction(view)) return false;
        if (hasOpaqueBackground(view, 0)) return true;
        return false;
    }

    private static boolean hasOpaqueBackground(View view, int depth) {
        if (view == null || depth > 2 || !view.isShown()) return false;
        Drawable bg = view.getBackground();
        if (bg != null && !(bg instanceof ChatGlassSurface)) {
            if (bg instanceof ColorDrawable) {
                if (Color.alpha(((ColorDrawable) bg).getColor()) > 0) return true;
            } else {
                return true;
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (hasOpaqueBackground(group.getChildAt(i), depth + 1)) return true;
            }
        }
        return false;
    }

    private static boolean isPanelType(View view) {
        String name = view.getClass().getName();
        return PANEL.equals(name) || APP_PANEL.equals(name) || SMILEY_PANEL.equals(name);
    }

    private static boolean isDescendant(View root, View target) {
        for (View current = target; current != null;
             current = current.getParent() instanceof View ? (View) current.getParent() : null) {
            if (current == root) return true;
        }
        return false;
    }

    private static float clamp(float value, float min, float max) {
        return max < min ? min : Math.max(min, Math.min(max, value));
    }

    private static final class Slot {
        final View view;
        final RectF rect;
        Slot(View view, RectF rect) { this.view = view; this.rect = rect; }
    }

    private static final class Parts {
        final ViewGroup row;
        final View left, center, emoji, right;
        final EditText editor;
        Parts(ViewGroup row, View left, View center, View emoji, View right, EditText editor) {
            this.row = row; this.left = left; this.center = center; this.emoji = emoji; this.right = right;
            this.editor = editor;
        }
    }

    private static ActionIconDrawable styleAction(View slot, int id, ActionIconDrawable current, boolean dark) {
        View target = slot == null ? null : slot.findViewById(id);
        if (current != null && current.view != target) current.restore();
        if (!(target instanceof ImageView image) || image.getDrawable() == null) return null;
        // The footer may be adopted again while its previous style is still attached.
        if (image.getDrawable() instanceof ActionIconDrawable existing) {
            if (existing.dark != dark) {
                existing.dark = dark;
                existing.invalidateSelf();
            }
            return existing;
        }
        if (!image.isShown()) return null;
        ActionIconDrawable icon = new ActionIconDrawable(image, dark, id == VOICE_ACTION);
        image.setImageDrawable(icon);
        return icon;
    }

    /** The surrounding glass already provides the circular outline. */
    private static final class ActionIconDrawable extends Drawable {
        final ImageView view;
        final Drawable original;
        final boolean voice;
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF shape = new RectF();
        boolean dark;
        int alpha = 255;

        ActionIconDrawable(ImageView view, boolean dark, boolean voice) {
            this.view = view;
            this.original = view.getDrawable();
            this.dark = dark;
            this.voice = voice;
            if (voice) paint.setStrokeCap(Paint.Cap.ROUND);
        }

        void restore() {
            if (view.getDrawable() == this) view.setImageDrawable(original);
        }

        @Override public int getIntrinsicWidth() { return original.getIntrinsicWidth(); }
        @Override public int getIntrinsicHeight() { return original.getIntrinsicHeight(); }
        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            float unit = Math.min(b.width(), b.height()) / 32f;
            if (unit <= 0f) return;
            float x = (b.left + b.right) / 2f, y = (b.top + b.bottom) / 2f;
            paint.setColor((alpha << 24) | (dark ? 0xEDEDED : 0x191919));
            if (voice) {
                float source = x - 7.5f * unit;
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(source, y, 1.65f * unit, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2f * unit);
                for (int i = 1; i <= 3; i++) {
                    float r = i * 5.2f * unit;
                    shape.set(source - r, y - r, source + r, y + r);
                    canvas.drawArc(shape, -36f, 72f, false, paint);
                }
            } else {
                shape.set(x - 10 * unit, y - unit, x + 10 * unit, y + unit);
                canvas.drawRoundRect(shape, unit, unit, paint);
                shape.set(x - unit, y - 10 * unit, x + unit, y + 10 * unit);
                canvas.drawRoundRect(shape, unit, unit, paint);
            }
        }

        @Override public void setAlpha(int value) { alpha = value; invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Gives the native send action the same layout slot as its neighboring plus icon. */
    private static final class SendButtonStyle {
        private static final ColorStateList HIDDEN_TEXT = ColorStateList.valueOf(Color.TRANSPARENT);
        final TextView view;
        final SendIconDrawable icon;
        Drawable background;
        ColorStateList textColors, backgroundTint;
        ViewGroup.LayoutParams params;
        int originalWidth, ownedWidth = -1;
        int originalLeft, originalRight, ownedLeft, ownedRight;

        SendButtonStyle(TextView view, float density) {
            this.view = view;
            icon = new SendIconDrawable(density);
            background = view.getBackground();
            textColors = view.getTextColors();
            backgroundTint = view.getBackgroundTintList();
        }

        void apply() {
            matchIconSlot();
            if (view.getBackgroundTintList() != null) {
                backgroundTint = view.getBackgroundTintList();
                view.setBackgroundTintList(null);
            }
            if (view.getBackground() != icon) {
                background = view.getBackground();
                view.setBackground(icon);
            }
            if (view.getTextColors() != HIDDEN_TEXT) {
                textColors = view.getTextColors();
                view.setTextColor(HIDDEN_TEXT);
            }
        }

        private void matchIconSlot() {
            if (!(view.getParent() instanceof ViewGroup)) return;
            ViewGroup parent = (ViewGroup) view.getParent();
            View iconView = null;
            for (int i = 0; i < parent.getChildCount(); i++) {
                View child = parent.getChildAt(i);
                if (child instanceof ImageView && child.isClickable()
                        && ((ImageView) child).getDrawable() != null) {
                    iconView = child;
                    break;
                }
            }
            if (iconView == null || iconView.getLayoutParams() == null || view.getLayoutParams() == null) return;
            ViewGroup.LayoutParams iconParams = iconView.getLayoutParams();
            int width = iconParams.width > 0 ? iconParams.width : iconView.getWidth();
            if (width <= 0) return;
            ViewGroup.LayoutParams current = view.getLayoutParams();
            if (params != current) {
                params = current;
                originalWidth = params.width;
                ownedWidth = -1;
                if (params instanceof ViewGroup.MarginLayoutParams) {
                    ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) params;
                    originalLeft = margins.leftMargin; originalRight = margins.rightMargin;
                    ownedLeft = originalLeft; ownedRight = originalRight;
                }
            }
            if (ownedWidth >= 0 && params.width != ownedWidth) originalWidth = params.width;
            boolean changed = params.width != width;
            params.width = width; ownedWidth = width;
            if (params instanceof ViewGroup.MarginLayoutParams && iconParams instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) params;
                ViewGroup.MarginLayoutParams iconMargins = (ViewGroup.MarginLayoutParams) iconParams;
                if (margins.leftMargin != ownedLeft) originalLeft = margins.leftMargin;
                if (margins.rightMargin != ownedRight) originalRight = margins.rightMargin;
                ownedLeft = iconMargins.leftMargin; ownedRight = iconMargins.rightMargin;
                changed |= margins.leftMargin != ownedLeft || margins.rightMargin != ownedRight;
                margins.leftMargin = ownedLeft; margins.rightMargin = ownedRight;
            }
            if (changed) view.setLayoutParams(params);
        }

        void restore() {
            if (view.getBackground() == icon) view.setBackground(background);
            if (view.getBackgroundTintList() == null) view.setBackgroundTintList(backgroundTint);
            if (view.getTextColors() == HIDDEN_TEXT) view.setTextColor(textColors);
            if (params != null && view.getLayoutParams() == params) {
                if (params.width == ownedWidth) params.width = originalWidth;
                if (params instanceof ViewGroup.MarginLayoutParams) {
                    ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) params;
                    if (margins.leftMargin == ownedLeft) margins.leftMargin = originalLeft;
                    if (margins.rightMargin == ownedRight) margins.rightMargin = originalRight;
                }
                view.setLayoutParams(params);
            }
        }
    }

    /** Green circular send action, centered inside the native button's hit rectangle. */
    static final class SendIconDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path plane = new Path();
        private final float diameter;
        private int alpha = 255;
        private boolean enabled = true;

        SendIconDrawable(float density) { diameter = 32f * density; }

        @Override public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            float size = Math.min(diameter, Math.min(bounds.width(), bounds.height()));
            if (size <= 0f) return;
            float cx = (bounds.left + bounds.right) / 2f, cy = (bounds.top + bounds.bottom) / 2f;
            int opacity = enabled ? alpha : Math.round(alpha * 0.4f);
            paint.setColor((opacity << 24) | 0x07C160);
            canvas.drawCircle(cx, cy, size / 2f, paint);
            float unit = size * 0.625f / 24f;
            // Filled paper plane with a central notch, optically centered in the circle.
            plane.reset();
            plane.moveTo(cx - 9f * unit, cy - 9f * unit);
            plane.lineTo(cx + 10f * unit, cy);
            plane.lineTo(cx - 9f * unit, cy + 9f * unit);
            plane.lineTo(cx - 9f * unit, cy + 2f * unit);
            plane.lineTo(cx + 3f * unit, cy);
            plane.lineTo(cx - 9f * unit, cy - 2f * unit);
            plane.close();
            paint.setColor((opacity << 24) | 0xFFFFFF);
            canvas.drawPath(plane, paint);
        }

        @Override public boolean isStateful() { return true; }
        @Override protected boolean onStateChange(int[] state) {
            boolean next = false;
            for (int value : state) if (value == android.R.attr.state_enabled) { next = true; break; }
            if (enabled == next) return false;
            enabled = next; invalidateSelf(); return true;
        }
        @Override public void setAlpha(int value) { alpha = value; invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    static final class SeparatedDrawable extends Drawable {
        private final View consumer;
        private final ChatGlassSurface glass;
        private final FloatingButtonPress.Group press;
        private final LiquidGlassDecoration leftShadow = new LiquidGlassDecoration();
        private final LiquidGlassDecoration centerShadow = new LiquidGlassDecoration();
        private final LiquidGlassDecoration rightShadow = new LiquidGlassDecoration();
        private final LiquidGlassDecoration panelShadow = new LiquidGlassDecoration();
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF leftRect = new RectF();
        private final RectF centerRect = new RectF();
        private final RectF rightRect = new RectF();
        private final RectF panelRect = new RectF();
        private View leftView, rightView;
        private float centerRadius, rightRadius, panelRadius, density = 1f;
        private int color = 0xFFF7F7F7, glassMode = ChatGlassSurface.PLAIN, glassBlur, elevationDp;
        private boolean dark;
        private long materialRevision = -1;

        SeparatedDrawable(View consumer, FloatingButtonPress.Group press) {
            this.consumer = consumer;
            this.press = press;
            this.glass = new ChatGlassSurface(consumer).material("chat_footer");
            this.stroke.setStyle(Paint.Style.STROKE);
        }

        void update(RectF nextLeft, View nextLeftView,
                    RectF nextCenter, float nextCenterRadius,
                    RectF nextRight, View nextRightView, float nextRightRadius,
                    RectF nextPanel, float nextPanelRadius,
                    int nextColor, float nextDensity, boolean nextDark,
                    int nextGlassMode, int nextGlassBlur, int nextElevationDp) {
            boolean same = sameRect(leftRect, nextLeft)
                    && sameRect(centerRect, nextCenter)
                    && sameRect(rightRect, nextRight)
                    && sameRect(panelRect, nextPanel)
                    && Math.abs(centerRadius - nextCenterRadius) <= 0.5f
                    && Math.abs(rightRadius - nextRightRadius) <= 0.5f
                    && Math.abs(panelRadius - nextPanelRadius) <= 0.5f
                    && color == nextColor && density == nextDensity && dark == nextDark
                    && glassMode == nextGlassMode && glassBlur == nextGlassBlur
                    && elevationDp == nextElevationDp && materialRevision == GlassMaterialSettings.revision();
            materialRevision = GlassMaterialSettings.revision();
            leftRect.set(nextLeft); leftView = nextLeftView;
            centerRect.set(nextCenter); centerRadius = nextCenterRadius;
            rightRect.set(nextRight); rightView = nextRightView; rightRadius = nextRightRadius;
            panelRect.set(nextPanel); panelRadius = nextPanelRadius;
            color = nextColor; density = nextDensity; dark = nextDark;
            glassMode = nextGlassMode; glassBlur = nextGlassBlur; elevationDp = nextElevationDp;
            if (!same) invalidateSelf();
        }

        private static boolean sameRect(RectF a, RectF b) {
            if (a.isEmpty() && b.isEmpty()) return true;
            return Math.abs(a.left - b.left) <= 0.5f && Math.abs(a.top - b.top) <= 0.5f
                    && Math.abs(a.right - b.right) <= 0.5f && Math.abs(a.bottom - b.bottom) <= 0.5f;
        }

        @Override public void draw(Canvas canvas) {
            drawGlass(canvas);
            press.drawHostFeedback(canvas);
        }

        private void drawGlass(Canvas canvas) {
            if (panelRect.isEmpty() && (leftView == null || press.scaleFor(leftView) == 1f)
                    && (rightView == null || press.scaleFor(rightView) == 1f)) {
                glass.material("chat_footer").configure(color, centerRadius, density, dark, glassMode, glassBlur);
                float lr = leftRect.height() / 2f;
                if (glass.drawRow(canvas, leftRect, lr, elevationDp > 0 ? leftShadow : null,
                        centerRect, centerRadius, elevationDp > 0 ? centerShadow : null,
                        rightRect, rightRadius, elevationDp > 0 ? rightShadow : null)) {
                    if (dark) {
                        stroke.setStrokeWidth(Math.max(1f, density));
                        stroke.setColor(0x24FFFFFF);
                        canvas.drawRoundRect(leftRect, lr, lr, stroke);
                        canvas.drawRoundRect(centerRect, centerRadius, centerRadius, stroke);
                        canvas.drawRoundRect(rightRect, rightRadius, rightRadius, stroke);
                    }
                    return;
                }
            }
            drawPill(canvas, 0, leftShadow, leftRect, leftRect.height() / 2f, leftView);
            drawPill(canvas, 1, centerShadow, centerRect, centerRadius, null);
            drawPill(canvas, 2, rightShadow, rightRect, rightRadius, rightView);
            drawPill(canvas, 3, panelShadow, panelRect, panelRadius, null);
        }

        private void drawPill(Canvas canvas, int regionId, LiquidGlassDecoration shadow, RectF rect,
                              float radius, View pressTarget) {
            if (rect.isEmpty()) return;
            float scale = pressTarget != null ? press.scaleFor(pressTarget) : 1f;
            int save = scale != 1f ? canvas.save() : Integer.MIN_VALUE;
            if (save != Integer.MIN_VALUE) canvas.scale(scale, scale, rect.centerX(), rect.centerY());
            if (elevationDp > 0) shadow.dropShadow(canvas, rect, radius, density, dark);
            String component = regionId == 3 ? "chat_panels" : "chat_footer";
            int mode = regionId == 3 ? ChatGlassSurface.mode(component) : glassMode;
            int blur = regionId == 3 ? ChatGlassSurface.blurRadiusDp(component, mode) : glassBlur;
            glass.material(component).configure(color, radius, density, dark, mode, blur);
            glass.setBounds((int) Math.floor(rect.left), (int) Math.floor(rect.top),
                    (int) Math.ceil(rect.right), (int) Math.ceil(rect.bottom));
            glass.drawRegion(canvas, regionId);
            if (dark) {
                stroke.setStrokeWidth(Math.max(1f, density));
                stroke.setColor(0x24FFFFFF);
                canvas.drawRoundRect(rect, radius, radius, stroke);
            }
            if (save != Integer.MIN_VALUE) canvas.restoreToCount(save);
        }

        void stop() {
            glass.stop();
            leftShadow.release();
            centerShadow.release();
            rightShadow.release();
            panelShadow.release();
            leftRect.set(0f, 0f, 0f, 0f);
            centerRect.set(0f, 0f, 0f, 0f);
            rightRect.set(0f, 0f, 0f, 0f);
            panelRect.set(0f, 0f, 0f, 0f);
            leftView = null;
            rightView = null;
        }

        @Override public void getOutline(Outline outline) { outline.setEmpty(); }
        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter filter) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
