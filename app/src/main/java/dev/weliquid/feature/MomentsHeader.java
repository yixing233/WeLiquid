package dev.weliquid.feature;

import android.view.View;
import android.view.Gravity;
import android.widget.TextView;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/** Compact only the native profile header of the improved timeline. */
final class MomentsHeader {
    static final String KEY = "moments_profile_layout";
    private static final int CENTER = 1, LEFT = 2, HIDDEN = 3;
    private final ViewGroup list;
    private final int[] at = new int[2];
    private View wrapper, panel, cover, shade, avatar, toolbar, nickname;
    private float avatarX, avatarY, nicknameX, nicknameY, profileOffset;
    private int normalMargin, profileHeight, avatarVisibility, nameVisibility, gravity, alignment, mode = -1;
    private int originalBottom, appliedBottom;
    private int originalHeight, originalMargin, appliedMargin, viewportWidth;
    private float coverAlpha, shadeAlpha;
    private View refreshIcon;
    private float originalRefreshX, appliedRefreshX;

    MomentsHeader(ViewGroup list) { this.list = list; }

    boolean update(boolean enabled, int layout) {
        if ((!enabled && (wrapper != null || refreshIcon != null))
                || (wrapper != null && viewportWidth != list.getWidth())) {
            restore();
            return false;
        }
        if (!enabled) return false;
        if (refreshIcon == null && list.getParent() instanceof ViewGroup parent) {
            // The native refresh indicator is a sibling, not part of the scrolling cover.
            for (int i = 0; i < parent.getChildCount(); i++) {
                View icon = parent.getChildAt(i);
                if (icon.getId() != 0x7f0961ef || !icon.getClass().getName().endsWith(".QFadeImageView")) continue;
                refreshIcon = icon;
                originalRefreshX = icon.getTranslationX();
                appliedRefreshX = originalRefreshX + 24f * list.getResources().getDisplayMetrics().density;
                icon.setTranslationX(appliedRefreshX);
                break;
            }
        }
        if (list.getChildCount() == 0) return false;
        // RecyclerView may temporarily cache the header just outside the viewport.
        // Restoring its full height there makes it re-enter hundreds of pixels too tall.
        if (wrapper != null && wrapper.getParent() != list) {
            View candidate = list.getChildAt(0);
            if (!(candidate instanceof FrameLayout) || candidate.findViewById(0x7f094ce1) == null) return false;
            restore();
        }
        if (wrapper == null) {
            View first = list.getChildAt(0);
            if (!(first instanceof FrameLayout) || first.getHeight() == 0) return false;
            View body = first.findViewById(0x7f094ce1);
            if (body == null || body.getParent() != first || !(body.getLayoutParams() instanceof FrameLayout.LayoutParams lp)) return false;
            cover = body.findViewById(0x7f093893);
            shade = body.findViewById(0x7f09388f);
            avatar = body.findViewById(0x7f0906e8);
            nickname = body.findViewById(0x7f095cc1);
            if (cover == null || shade == null || avatar == null || avatar.getTop() <= 0
                    || !(nickname instanceof TextView label) || nickname.getParent() != body || avatar.getParent() != body
                    || !cover.getClass().getName().endsWith(".SnsImproveCoverLayout")) return false;
            toolbar = MomentsTopBarCards.findToolbar(list.getRootView());
            if (toolbar == null || toolbar.getHeight() <= 0) return false;
            // Measure once at rest. During pull-to-refresh both the list's window
            // position and the native cover height can change on every frame.
            toolbar.getLocationInWindow(at);
            int target = at[1] + toolbar.getHeight() + Math.round(10 * list.getResources().getDisplayMetrics().density);
            list.getLocationInWindow(at);
            target -= at[1] + list.getPaddingTop();
            if (target < 0 || avatar.getTop() + lp.topMargin <= target || body.getHeight() < avatar.getBottom()) return false;
            normalMargin = target - avatar.getTop();
            View hints = body.findViewById(0x7f09389e);
            int end = hints != null && hints.getTop() >= avatar.getBottom() ? hints.getTop() : body.getHeight();
            profileHeight = end - avatar.getTop();
            originalBottom = lp.bottomMargin;
            avatarVisibility = avatar.getVisibility();
            nameVisibility = nickname.getVisibility();
            gravity = label.getGravity();
            alignment = label.getTextAlignment();
            avatarX = avatar.getTranslationX();
            nicknameX = nickname.getTranslationX();
            viewportWidth = list.getWidth();
            wrapper = first;
            panel = body;
            originalHeight = first.getLayoutParams().height;
            originalMargin = lp.topMargin;
            coverAlpha = cover.getAlpha();
            shadeAlpha = shade.getAlpha();
            avatarY = avatar.getTranslationY();
            nicknameY = nickname.getTranslationY();
            // Share the existing space above the first post, without moving unread hints.
            profileOffset = Math.min(12f * list.getResources().getDisplayMetrics().density,
                    Math.max(0, (cover.getBottom() - avatar.getTop()) * .28f));
        }
        boolean center = layout == CENTER, left = layout == LEFT, hidden = layout == HIDDEN;
        float dp = list.getResources().getDisplayMetrics().density;
        if (mode != layout) {
            mode = layout;
            TextView label = (TextView) nickname;
            avatar.setVisibility(hidden ? View.INVISIBLE : avatarVisibility);
            label.setVisibility(hidden ? View.INVISIBLE : nameVisibility);
            label.setTextAlignment(center || left ? View.TEXT_ALIGNMENT_GRAVITY : alignment);
            label.setGravity(center ? Gravity.CENTER : left ? Gravity.LEFT | Gravity.CENTER_VERTICAL : gravity);
        }
        // Mirror the native hit boxes together, or stack them on the same axis.
        float ax = center ? (panel.getWidth() - avatar.getWidth()) * .5f - avatar.getLeft()
                : left ? panel.getWidth() - avatar.getRight() - avatar.getLeft() : avatarX;
        float nx = center ? (panel.getWidth() - nickname.getWidth()) * .5f - nickname.getLeft()
                : left ? panel.getWidth() - nickname.getRight() - nickname.getLeft() : nicknameX;
        if (avatar.getTranslationX() != ax) avatar.setTranslationX(ax);
        if (nickname.getTranslationX() != nx) nickname.setTranslationX(nx);
        float y = center ? 0 : avatarY + profileOffset;
        if (avatar.getTranslationY() != y) avatar.setTranslationY(y);
        if (nickname.getHeight() > 0) {
            float labelY = center ? avatar.getBottom() + 4 * dp - nickname.getTop()
                    : y + (avatar.getTop() + avatar.getBottom()
                    - nickname.getTop() - nickname.getBottom()) * .5f;
            if (nickname.getTranslationY() != labelY) nickname.setTranslationY(labelY);
        }
        // FrameLayout already includes the negative margin in its desired height.
        // A fixed row height would constrain the avatar as the cover stretches.
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) panel.getLayoutParams();
        ViewGroup.LayoutParams row = wrapper.getLayoutParams();
        if (cover.getAlpha() != 0) cover.setAlpha(0);
        if (shade.getAlpha() != 0) shade.setAlpha(0);
        // Collapse just the profile; preserve pull distance and any unread banner.
        appliedMargin = normalMargin - (hidden ? profileHeight : 0);
        appliedBottom = originalBottom + (center ? Math.max(0, avatar.getHeight() + nickname.getHeight()
                + Math.round(16 * dp) - profileHeight) : 0);
        if (lp.topMargin == appliedMargin && lp.bottomMargin == appliedBottom && row.height == ViewGroup.LayoutParams.WRAP_CONTENT) return false;
        lp.topMargin = appliedMargin;
        lp.bottomMargin = appliedBottom;
        row.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        panel.requestLayout();
        wrapper.requestLayout();
        return true;
    }

    void restore() {
        if (refreshIcon != null && refreshIcon.getTranslationX() == appliedRefreshX)
            refreshIcon.setTranslationX(originalRefreshX);
        refreshIcon = null;
        if (wrapper == null) return;
        mode = -1;
        avatar.setVisibility(avatarVisibility);
        nickname.setVisibility(nameVisibility);
        nickname.setTextAlignment(alignment);
        ((TextView) nickname).setGravity(gravity);
        avatar.setTranslationX(avatarX);
        nickname.setTranslationX(nicknameX);
        avatar.setTranslationY(avatarY);
        nickname.setTranslationY(nicknameY);
        if (cover.getAlpha() == 0) cover.setAlpha(coverAlpha);
        if (shade.getAlpha() == 0) shade.setAlpha(shadeAlpha);
        if (panel.getLayoutParams() instanceof ViewGroup.MarginLayoutParams lp) {
            if (lp.topMargin == appliedMargin) lp.topMargin = originalMargin;
            if (lp.bottomMargin == appliedBottom) lp.bottomMargin = originalBottom;
        }
        if (wrapper.getLayoutParams().height == ViewGroup.LayoutParams.WRAP_CONTENT) wrapper.getLayoutParams().height = originalHeight;
        panel.requestLayout();
        wrapper.requestLayout();
        wrapper = panel = cover = shade = avatar = toolbar = nickname = null;
    }
}
