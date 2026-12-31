package android.graphics.drawable;
import android.graphics.Canvas;
public class Drawable {
    public interface Callback {
        void invalidateDrawable(Drawable who);
        void scheduleDrawable(Drawable who, Runnable task, long when);
        void unscheduleDrawable(Drawable who, Runnable task);
    }
    private Callback callback;
    public void setCallback(Callback value) { callback = value; }
    public Callback getCallback() { return callback; }
    public void invalidateSelf() { if (callback != null) callback.invalidateDrawable(this); }
    public void scheduleSelf(Runnable task, long when) {
        if (callback != null) callback.scheduleDrawable(this, task, when);
    }
    public void unscheduleSelf(Runnable task) {
        if (callback != null) callback.unscheduleDrawable(this, task);
    }
    public int opacity = -1;
    public String content = "host-background";
    public int failDraws, alpha = 255, level;
    private int[] state = new int[0];
    public int getAlpha() { return alpha; }
    public int getIntrinsicWidth() { return -1; }
    public int getIntrinsicHeight() { return -1; }
    public void setAlpha(int value) { alpha = value; }
    public void setColorFilter(android.graphics.ColorFilter value) { }
    public int getLevel() { return level; }
    public boolean setLevel(int value) {
        if (level == value) return false;
        level = value;
        return onLevelChange(value);
    }
    protected boolean onLevelChange(int value) { return false; }
    public boolean setLayoutDirection(int value) { return onLayoutDirectionChanged(value); }
    public boolean onLayoutDirectionChanged(int value) { return false; }
    public boolean isStateful() { return false; }
    public int[] getState() { return state; }
    public boolean setState(int[] value) {
        if (java.util.Arrays.equals(state, value)) return false;
        state = value.clone();
        return onStateChange(state);
    }
    protected boolean onStateChange(int[] value) { return false; }
    private final android.graphics.Rect bounds = new android.graphics.Rect();
    public android.graphics.Rect getBounds() { return bounds; }
    public void setBounds(int l, int t, int r, int b) {
        if (bounds.left == l && bounds.top == t && bounds.right == r && bounds.bottom == b) return;
        bounds.set(l, t, r, b);
        onBoundsChange(bounds);
    }
    protected void onBoundsChange(android.graphics.Rect value) { }
    public void setBounds(android.graphics.Rect value) { setBounds(value.left, value.top, value.right, value.bottom); }
    public int getOpacity() { return opacity; }
    public void getOutline(android.graphics.Outline outline) { }
    public void draw(Canvas canvas) {
        canvas.mark(content); canvas.mark("background-bounds:" + bounds.right + "x" + bounds.bottom);
        if (failDraws > 0) { failDraws--; throw new IllegalStateException("background draw failure"); }
    }
}
