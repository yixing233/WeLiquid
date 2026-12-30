package dev.weliquid.feature;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;
import android.view.animation.AnimationUtils;
import android.widget.ImageView;
import java.lang.ref.WeakReference;
final class BubbleGlass {
    static final LiveBackdrop current = new LiveBackdrop();
    static LiveBackdrop acquireLive(View owner) { current.users++; return current; }
    static boolean released() { return current.users == 0; }
    static final class Source {
        final View view = new View();
        final Drawable drawable = new Drawable();
        final boolean image = false;
        Source() {
            view.width = 1200;
            view.height = 2670;
            drawable.content = "wallpaper-only";
        }
    }
    static Source wallpaper = new Source();
    static int lookups;
    static Source findSource(View bubble) { lookups++; return wallpaper; }
    static BubbleSourceStamp stamp(Source source, View view) {
        return new BubbleSourceStamp(view, source.drawable, new int[]{view.width, view.height});
    }
    // Production LiveBackdrop
}
