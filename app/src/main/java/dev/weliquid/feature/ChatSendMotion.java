package dev.weliquid.feature;

import android.animation.ValueAnimator;
import android.view.View;
import android.view.animation.Animation;
import android.view.animation.LinearInterpolator;
import android.view.animation.Transformation;

/** Draw-only transform so the recycler and swipe gestures keep their own positions. */
final class ChatSendMotion extends Animation {
    static final int TAIL_WINDOW = 4;
    private final long messageId;
    private final View row;
    private final float anchorX, lift, shrink;
    private int checks = 3;
    private ChatSendMorph morph;

    private ChatSendMotion(View row, long messageId) {
        this.messageId = messageId;
        this.row = row;
        float density = row.getResources().getDisplayMetrics().density;
        anchorX = row.getWidth() - 32 * density;
        lift = Math.min(16 * density, Math.max(0, clearance()));
        shrink = Math.min(.10f, 14 * density / Math.max(1, row.getHeight()));
        setDuration(280);
        setInterpolator(new LinearInterpolator());
    }

    static ChatSendMotion play(View row, long id, View bubble) {
        if (row.getHeight() <= 0 || row.getAnimation() != null || !ValueAnimator.areAnimatorsEnabled()) return null;
        ChatSendMotion motion = new ChatSendMotion(row, id);
        if (bubble != null) motion.morph = ChatSendMorph.start(row, id, bubble);
        if (motion.morph == null) row.startAnimation(motion);
        return motion;
    }

    boolean targets(View tail) { return row == tail; }

    private int clearance() {
        if (!(row.getParent() instanceof View list)) return 0;
        int inset = Math.max(list.getPaddingBottom(), ChatTailSpacer.obstruction(list));
        return list.getHeight() - inset - row.getBottom();
    }

    // The first append can precede the layout that moves the tail decoration.
    boolean checkTail(View list) {
        if (row.getParent() != list || list.getHeight() <= 0) return false;
        if (morph == null ? row.getAnimation() != this : !morph.active()) return false;
        int overlap = -clearance();
        if (overlap > 0 && !list.isLayoutRequested() && list.canScrollVertically(1)) {
            list.scrollBy(0, overlap);
            return false;
        }
        return --checks > 0;
    }

    static void clearIfReused(View row, long id) {
        ChatSendMorph.clearIfReused(row, id);
        if (row.getAnimation() instanceof ChatSendMotion motion && motion.messageId != id) row.clearAnimation();
    }

    @Override protected void applyTransformation(float time, Transformation transform) {
        float remaining = 1 - time;
        float decay = remaining * remaining * remaining;
        // Slight overshoot on the way up, with the opacity settling first.
        float offset = decay * (1 - 2.25f * time);
        float scale = 1 - shrink * offset;
        transform.getMatrix().setScale(scale, scale, anchorX, row.getHeight());
        float space = Math.max(0, clearance() - row.getTranslationY());
        transform.getMatrix().postTranslate(0, Math.min(lift * offset, space));
        transform.setAlpha(1 - .84f * decay * decay);
    }
}
