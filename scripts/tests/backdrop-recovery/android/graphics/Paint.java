package android.graphics;

public final class Paint {
    public static final int ANTI_ALIAS_FLAG = 1;
    private int color;
    public Shader shader;
    public Paint(int flags) { }
    public void setColor(int color) { this.color = color; }
    public int getColor() { return color; }
    public void setShader(Shader value) { shader = value; }
    public void setBlendMode(BlendMode value) { }
}
