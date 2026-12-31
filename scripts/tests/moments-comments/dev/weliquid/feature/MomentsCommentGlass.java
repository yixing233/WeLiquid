package dev.weliquid.feature;
/** Layout checks isolate GPU rendering; real material is verified in the module build/device. */
final class MomentsCommentGlass {
    static int draws, releases;
    MomentsCommentGlass(android.view.View owner, float dp, boolean dark) {}
    boolean draw(android.graphics.Canvas canvas, android.graphics.RectF rect) { draws++; return false; }
    void release() { releases++; }
}
