package android.graphics;

public class Paint {
    private int alpha = 255;
    private float strokeWidth;

    public int getAlpha() { return alpha; }
    public void setAlpha(int value) { alpha = value; }
    public float getStrokeWidth() { return strokeWidth; }
    public void setStrokeWidth(float value) { strokeWidth = value; }
}
