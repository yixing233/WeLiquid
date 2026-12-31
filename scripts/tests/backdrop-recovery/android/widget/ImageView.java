package android.widget;

import android.graphics.drawable.Drawable;
import android.os.SystemClock;

public class ImageView extends android.view.View implements Drawable.Callback {
    private Drawable drawable;
    public Drawable getDrawable() { return drawable; }
    public int imageAlpha = 255;
    public int getImageAlpha() { return imageAlpha; }
    public void setImageDrawable(Drawable value) {
        if (drawable == value) return;
        if (drawable != null) drawable.setCallback(null);
        drawable = value;
        if (value != null) {
            value.setCallback(this);
            value.setBounds(0, 0, width, height);
        }
    }
    @Override public void invalidateDrawable(Drawable who) { invalidate(); }
    @Override public void scheduleDrawable(Drawable who, Runnable task, long when) {
        postDelayed(task, Math.max(0L, when - SystemClock.uptimeMillis()));
    }
    @Override public void unscheduleDrawable(Drawable who, Runnable task) { removeCallbacks(task); }
    public int getPaddingLeft() { return 0; }
    public int getPaddingTop() { return 0; }
    public android.graphics.Matrix getImageMatrix() { return matrix; }
}
