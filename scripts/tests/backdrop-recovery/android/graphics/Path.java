package android.graphics;

public final class Path {
    public float[] radii;
    public enum Direction { CW }
    public void reset() { }
    public void addRoundRect(RectF rect, float x, float y, Direction direction) { }
    public void addRoundRect(RectF rect, float[] radii, Direction direction) { this.radii=radii.clone(); }
    public void addRoundRect(float left, float top, float right, float bottom, float x, float y, Direction direction) { }
}
