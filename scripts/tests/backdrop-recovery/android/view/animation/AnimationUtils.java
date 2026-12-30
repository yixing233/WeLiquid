package android.view.animation;

public final class AnimationUtils {
    private static long frame;
    public static long currentAnimationTimeMillis() { return frame; }
    public static void nextFrame() { frame += 8; }
}
