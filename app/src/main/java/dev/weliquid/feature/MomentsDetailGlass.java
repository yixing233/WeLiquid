package dev.weliquid.feature;

import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;

import java.util.IdentityHashMap;
import java.util.Iterator;

final class MomentsDetailGlass {
    private static final int LIST = 0x7f0902f0, COMMENT_ROW = 0x7f09141a;
    private static final int EMOJI = 0x7f0902f2, PHOTO = 0x7f0937e6;
    private static final int SEND_IDLE = 0x7f0902f4, SEND_READY = 0x7f0902ed;
    private final View decor;
    private final float density;
    private final boolean dark;
    private final IdentityHashMap<View, Fill> fills = new IdentityHashMap<>();
    private final Rect actionInsets = new Rect();
    private ListView list;
    private Reactions reactions;
    private boolean pass;

    MomentsDetailGlass(View decor) {
        this.decor = decor;
        density = decor.getResources().getDisplayMetrics().density;
        dark = SettingsTheme.isDark(decor.getContext());
    }

    void sync(View bar, int editorId, int footerId) {
        pass = !pass;
        if (list == null || !list.isAttachedToWindow()) {
            if (reactions != null) reactions.glass.release();
            list = decor.findViewById(LIST) instanceof ListView rows ? rows : null;
            reactions = list == null ? null : new Reactions(list, density, dark);
        }
        if (list != null) syncRows();
        if (bar != null && bar.isAttachedToWindow()) {
            for (View layer = bar; layer != decor && layer.getParent() instanceof View parent; layer = parent) {
                replace(layer, null);
                if (layer.getId() == footerId) break;
            }
            View editor = bar.findViewById(editorId);
            if (editor != null && editor.getParent() instanceof View container) {
                card(container, 12f * density);
                replace(editor, null);
                if (editor instanceof ViewGroup group && group.getChildCount() > 0
                        && group.getChildAt(0).getId() == editorId) replace(group.getChildAt(0), null);
            }
            iconCard(bar);
            send(bar.findViewById(SEND_IDLE));
            send(bar.findViewById(SEND_READY));
        }
        for (Iterator<Fill> iterator = fills.values().iterator(); iterator.hasNext();) {
            Fill fill = iterator.next();
            if (fill.pass == pass) continue;
            fill.restore();
            iterator.remove();
        }
    }

    private void iconCard(View bar) {
        View emoji = bar.findViewById(EMOJI);
        View photo = bar.findViewById(PHOTO);
        if (emoji == null || photo == null || !(emoji.getParent() instanceof ViewGroup row)
                || row != photo.getParent() || row == bar) return;
        boolean hasEmoji = emoji.getVisibility() == View.VISIBLE && emoji.getWidth() > 0;
        boolean hasPhoto = photo.getVisibility() == View.VISIBLE && photo.getWidth() > 0;
        if (!hasEmoji && !hasPhoto) return;
        View first = hasEmoji ? emoji : photo;
        View last = hasPhoto ? photo : emoji;
        int pad = Math.round(4f * density);
        int left = Math.max(0, Math.min(first.getLeft(), last.getLeft()) - pad);
        int top = Math.max(0, Math.min(first.getTop(), last.getTop()) - pad);
        int right = Math.max(0, row.getWidth() - Math.max(first.getRight(), last.getRight()) - pad);
        int bottom = Math.max(0, row.getHeight() - Math.max(first.getBottom(), last.getBottom()) - pad);
        Fill fill = fills.computeIfAbsent(row, Fill::new);
        if (fill.glass == null) fill.glass = new WallpaperGlass(row, "chat_footer", 12f * density, dark).liquid();
        if (fill.card == null || actionInsets.left != left || actionInsets.top != top
                || actionInsets.right != right || actionInsets.bottom != bottom) {
            actionInsets.set(left, top, right, bottom);
            fill.card = new InsetDrawable(fill.glass, left, top, right, bottom);
        }
        replace(row, fill.card);
    }

    private void send(View view) {
        if (view == null || view.getWidth() <= 0 || view.getHeight() <= 0) return;
        card(view, Math.min(view.getWidth(), view.getHeight()) * .5f);
    }

    private void card(View view, float radius) {
        Fill fill = fills.computeIfAbsent(view, Fill::new);
        if (fill.glass == null || fill.radius != radius) {
            if (fill.glass != null) fill.glass.release();
            fill.radius = radius;
            fill.glass = new WallpaperGlass(view, "chat_footer", radius, dark).liquid();
            fill.card = fill.glass;
            if (view.getId() == SEND_READY) {
                GradientDrawable green = new GradientDrawable();
                green.setCornerRadius(radius);
                green.setColor(0xc506ae59);
                fill.card = new LayerDrawable(new Drawable[]{fill.glass, green});
            }
        }
        if (view.getId() == SEND_IDLE && view instanceof TextView label) {
            if (fill.ink == null) fill.ink = ColorStateList.valueOf(dark ? 0xb3ffffff : 0xa6242b35);
            if (label.getTextColors() != fill.ink) {
                fill.originalInk = label.getTextColors();
                label.setTextColor(fill.ink);
            }
        }
        replace(view, fill.card);
    }

    private void syncRows() {
        View first = null, last = null;
        for (int index = 0; index < list.getChildCount(); index++) {
            View row = list.getChildAt(index);
            if (row.getVisibility() != View.VISIBLE || row.getHeight() == 0) continue;
            if (row.getId() != COMMENT_ROW && !likes(row)) continue;
            if (first == null) first = row;
            last = row;
            replace(row, null);
            if (row instanceof ViewGroup group && row.getId() == COMMENT_ROW) {
                for (int child = 0; child < group.getChildCount(); child++) {
                    View body = group.getChildAt(child);
                    if (body instanceof ViewGroup && body.getWidth() == row.getWidth()) replace(body, null);
                }
            }
        }
        if (first == null) return;
        replace(list, reactions);
        reactions.position(first, last);
    }

    private static boolean likes(View row) {
        return row instanceof ViewGroup group && group.getChildCount() >= 2
                && group.getChildAt(0) instanceof ImageView
                && group.getChildAt(1).getClass().getName().equals("com.tencent.mm.plugin.sns.ui.x0");
    }

    private void replace(View view, Drawable background) {
        Fill fill = fills.get(view);
        if (fill == null) {
            if (view.getBackground() == background) return;
            fill = new Fill(view);
            fills.put(view, fill);
        }
        fill.pass = pass;
        if (view.getBackground() != fill.applied) fill.original = WallpaperUnderlay.originalBackground(view);
        fill.applied = background;
        if (view.getBackground() != background) DiscoverPageCards.setBackgroundKeepingPadding(view, background);
    }

    void release() {
        for (Fill fill : fills.values()) fill.restore();
        fills.clear();
        if (reactions != null) reactions.glass.release();
    }

    private static final class Fill {
        final View view;
        Drawable original, applied;
        WallpaperGlass glass;
        Drawable card;
        float radius;
        ColorStateList originalInk, ink;
        boolean pass;

        Fill(View view) {
            this.view = view;
            original = WallpaperUnderlay.originalBackground(view);
        }

        void restore() {
            if (view.getBackground() == applied) DiscoverPageCards.setBackgroundKeepingPadding(view, original);
            if (originalInk != null && view instanceof TextView label && label.getTextColors() == ink)
                label.setTextColor(originalInk);
            if (glass != null) glass.release();
        }
    }

    private static final class Reactions extends Drawable {
        final MomentsCommentGlass glass;
        final RectF bounds = new RectF();

        Reactions(View list, float density, boolean dark) {
            glass = new MomentsCommentGlass(list, density, dark);
        }

        void position(View first, View last) {
            if (bounds.left == first.getLeft() && bounds.right == first.getRight()
                    && bounds.top == first.getTop() && bounds.bottom == last.getBottom()) return;
            bounds.set(first.getLeft(), first.getTop(), first.getRight(), last.getBottom());
            invalidateSelf();
        }

        @Override public void draw(Canvas canvas) { glass.draw(canvas, bounds); }
        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter filter) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
