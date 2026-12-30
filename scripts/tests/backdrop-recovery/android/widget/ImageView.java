package android.widget;

public class ImageView extends android.view.View {
    private android.graphics.drawable.Drawable drawable;
    private int imageAlpha = 255;
    private boolean colorModified;
    public android.graphics.drawable.Drawable getDrawable() { return drawable; }
    public void setImageDrawable(android.graphics.drawable.Drawable value) {
        if (drawable != null) drawable.setCallback(null);
        drawable = value;
        if (value != null) {
            value.setCallback(this);
            value.setBounds(0, 0, width, height);
            if (colorModified) value.setAlpha(imageAlpha);
        }
    }
    public void setImageAlpha(int value) {
        imageAlpha = value & 255;
        colorModified = true;
        if (drawable != null) drawable.setAlpha(imageAlpha);
    }
    public int getImageAlpha() { return imageAlpha; }
    public int getPaddingLeft() { return 0; }
    public int getPaddingTop() { return 0; }
    public android.graphics.Matrix getImageMatrix() { return matrix; }
}
